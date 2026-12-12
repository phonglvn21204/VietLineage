#!/usr/bin/env python3
"""Run-scoped evidence collection. Never use a production DB or reuse a run directory."""
import argparse
import hashlib
import json
import os
from pathlib import Path
import re
import shutil
import subprocess
import sys
import uuid
import xml.etree.ElementTree as ET

METRICS = ('LINE', 'BRANCH')
NAME = re.compile(r'[a-z][a-z0-9-]{0,63}\Z')
REPO = Path(__file__).resolve().parent.parent


def require(ok, message):
    if not ok:
        raise RuntimeError(message)


def git(*args):
    return subprocess.check_output(['git', *args], cwd=REPO)


def digest(path):
    require(path.is_file() and path.stat().st_size > 0, f'Missing/empty: {path}')
    return hashlib.sha256(path.read_bytes()).hexdigest()


def fingerprint(paths, root):
    h = hashlib.sha256()
    for path in sorted(paths):
        require(path.is_file(), f'Missing source/build input: {path}')
        h.update(path.relative_to(root).as_posix().encode() + b'\0')
        h.update(hashlib.sha256(path.read_bytes()).digest())
    return h.hexdigest()


def source():
    paths = set(git('ls-files', '-z', '--cached', '--others', '--exclude-standard',
                    '--', 'pom.xml', 'src', '.mvn', 'lombok.config', 'scripts/coverage-run.py')
                .decode('utf-8').strip('\0').split('\0'))
    return fingerprint([REPO / p for p in paths if p], REPO)


def class_hash(run):
    root = run / 'build'
    files = [p for folder in ('classes', 'test-classes') for p in (root / folder).rglob('*') if p.is_file()]
    require(any(p.suffix == '.class' and 'classes' in p.relative_to(root).parts for p in files), 'No production classes')
    require(any(p.suffix == '.class' and 'test-classes' in p.relative_to(root).parts for p in files), 'No test classes')
    return fingerprint(files, root)


def save(path, obj):
    path.write_text(json.dumps(obj, indent=2) + '\n', encoding='utf-8')


def load(path):
    return json.loads(path.read_text(encoding='utf-8'))


def mvn(run, log, *args, env=None):
    exe = shutil.which('mvn')
    require(exe, 'Maven not found')
    command = [exe, '-B', '-ntp', f'-Dvietlineage.build.directory={run / "build"}',
               '-Duser.timezone=UTC', '-Dlogging.level.root=WARN',
               '-Dspring.jpa.properties.hibernate.hbm2ddl.halt_on_error=true', *args]
    # Optional JVM arguments are supplied by the caller (not written to the manifest).
    if os.environ.get('VL_COVERAGE_ARG_LINE'):
        command.append('-DargLine=' + os.environ['VL_COVERAGE_ARG_LINE'])
    with log.open('xb') as output:
        result = subprocess.run(command, cwd=REPO, env=env, stdout=output, stderr=subprocess.STDOUT)
    require(result.returncode == 0, f'Maven exit {result.returncode}; see {log}')
    # JaCoCo can report a mismatched class as uncovered without failing Maven.
    raw = log.read_text(encoding='utf-8', errors='replace')
    require(not re.search(r'Execution data for class .* does not match|Classes in bundle .* do not match|execution data.*mismatch|Skipping JaCoCo execution', raw, re.I),
            f'JaCoCo data/class mismatch or skipped goal: {log}')


def validate_plan(plan, mode):
    require(isinstance(plan, list) and plan, 'Plan must be a nonempty list')
    names = set()
    for item in plan:
        require(isinstance(item, dict) and set(item) <= {'name', 'kind', 'tests', 'minTests'}, 'Unsupported plan key')
        name, kind = item.get('name'), item.get('kind')
        require(isinstance(name, str) and NAME.fullmatch(name) and name not in names, 'Invalid/duplicate group name')
        names.add(name)
        require(kind in ('h2', 'postgres', 'postgres-heritage', 'h2-diagnostic', 'browser', 'postgres-startup'), 'Invalid group kind')
        tests = item.get('tests')
        require(tests is None or isinstance(tests, str) and re.fullmatch(r'[A-Za-z0-9_$.,]+', tests), 'Specify exact class names, comma-separated, no patterns')
        require(type(item.get('minTests')) is int and item['minTests'] > 0, 'minTests must be a positive integer')
        if kind == 'h2':
            require(tests is None, 'H2 must run default discovery, not a subset')
        elif kind in ('h2-diagnostic', 'browser', 'postgres-startup'):
            require(tests == {'h2-diagnostic': 'EventH2ForeignKeyRaceVerification', 'browser': 'SandboxPaymentBrowserIT',
                              'postgres-startup': 'ExistingDatabaseStartupVerification'}[kind], 'Incorrect opt-in selector')
        else:
            require(tests is not None, 'Partition PostgreSQL into reviewed explicit class lists per isolated DB')
    require(sum(x['kind'] == 'h2' for x in plan) == 1, 'Exactly one H2 full group is required')
    if mode == 'acceptance':
        pg = [x for x in plan if x['kind'] in ('postgres', 'postgres-heritage')]
        require(pg, 'Acceptance requires PostgreSQL groups; H2 alone is not acceptance')
        # Check every default-discovery class bearing the native tag, not only an arbitrary PG smoke test.
        native = {p.stem for p in (REPO / 'src/test/java').rglob('*.java')
                  if re.match(r'(?:Test.*|.*(?:Test|Tests|TestCase))$', p.stem)
                  and re.search(r'(?m)^\s*@Tag\(\s*"postgres-concurrency"\s*\)', p.read_text(encoding='utf-8-sig'))}
        planned = {name.rsplit('.', 1)[-1] for item in pg for name in item['tests'].split(',')}
        require(native and native <= planned, f'Native tagged classes missing from plan: {sorted(native - planned)}')
    return plan


def init(run, mode, plan_path, expected_sha):
    head = git('rev-parse', 'HEAD').decode().strip()
    require(expected_sha is None or head == expected_sha, 'HEAD differs from requested base SHA')
    plan = validate_plan(load(plan_path), mode)
    require(not run.exists() and not run.is_relative_to(REPO), 'Use a NEW run directory outside the checkout')
    run.mkdir(parents=True)
    (run / 'groups').mkdir()
    manifest = {'runId': str(uuid.uuid4()), 'baseSha': head, 'sourceSha256': source(), 'mode': mode,
                'scope': 'declared H2/native/opt-in groups only; not full-system E2E', 'plan': plan, 'state': 'COMPILING'}
    save(run / 'manifest.json', manifest)
    mvn(run, run / 'compile.log', 'test-compile')
    manifest.update(classSha256=class_hash(run), state='READY')
    require(manifest['sourceSha256'] == source(), 'Source changed during compilation')
    save(run / 'manifest.json', manifest)


def stable(run, manifest):
    require(manifest['state'] == 'READY', 'Run has not compiled successfully or was already finished')
    require(git('rev-parse', 'HEAD').decode().strip() == manifest['baseSha'], 'HEAD changed')
    require(source() == manifest['sourceSha256'], 'Source changed; start a new run')
    require(class_hash(run) == manifest['classSha256'], 'Class/resources changed; start a new run')


def test_results(directory, minimum, selector=None):
    reports = sorted(directory.glob('TEST-*.xml'))
    require(reports, 'No Surefire XML reports')
    counts = dict(tests=0, failures=0, errors=0, skipped=0)
    executed_classes = set()
    for p in reports:
        digest(p)
        root = ET.parse(p).getroot()
        require(root.tag == 'testsuite', f'Invalid Surefire XML: {p}')
        cases = root.findall('testcase')
        actual = {'tests': len(cases), 'failures': sum(c.find('failure') is not None for c in cases),
                  'errors': sum(c.find('error') is not None for c in cases),
                  'skipped': sum(c.find('skipped') is not None for c in cases)}
        require(all(int(root.attrib[k]) == v for k, v in actual.items()), f'Surefire count mismatch: {p}')
        for case in cases:
            if case.find('skipped') is None:
                executed_classes.add(case.attrib['classname'].rsplit('.', 1)[-1].split('$', 1)[0])
        for k, v in actual.items():
            counts[k] += v
    require(counts['tests'] - counts['skipped'] >= minimum, f'Insufficient executed tests: {counts}')
    require(not any(counts[k] for k in ('failures', 'errors', 'skipped')), f'Failed/error/skipped tests: {counts}')
    if selector:
        requested = {name.rsplit('.', 1)[-1] for name in selector.split(',')}
        require(requested <= executed_classes, f'Selected classes without executed tests: {sorted(requested - executed_classes)}')
    return counts, {p.name: digest(p) for p in reports}


def report_data(path):
    digest(path)
    root = ET.parse(path).getroot()
    require(root.tag == 'report' and root.findall('sessioninfo'), 'Invalid JaCoCo report/session')
    classes = sorted(c.attrib['name'] for c in root.findall('./package/class'))
    require(classes and len(classes) == len(set(classes)), 'Empty or duplicate JaCoCo class inventory')
    result = {}
    for metric in METRICS:
        rows = [c for c in root.findall('counter') if c.get('type') == metric]
        require(len(rows) == 1, f'Missing or duplicate {metric} counter')
        missed, covered = int(rows[0].attrib['missed']), int(rows[0].attrib['covered'])
        require(missed >= 0 and covered >= 0 and missed + covered > 0, f'Invalid {metric} counter')
        result[metric] = {'covered': covered, 'total': covered + missed}
    # A native SQL-only verification can legitimately have zero covered Java lines.
    return result, classes


def exec_hash(path):
    value = digest(path)
    with path.open('rb') as f:
        require(f.read(3) == b'\x01\xc0\xc0', 'Invalid JaCoCo exec header')
    return value


def group_env(item):
    env = os.environ.copy()
    kind = item['kind']
    for secret in ('JWT_SECRET', 'OTP_PEPPER'):
        require(env.get(secret), f'Set synthetic test-only {secret}')
    require(not any(env.get(k) for k in ('SPRING_APPLICATION_JSON', 'SPRING_CONFIG_LOCATION', 'SPRING_CONFIG_ADDITIONAL_LOCATION')),
            'Remove external Spring config overrides')
    args = []
    if kind.startswith('postgres'):
        url = env.get('DB_URL', '')
        require(env.get('VL_COVERAGE_ISOLATED_PG') == 'true', 'Explicitly attest disposable, owned PostgreSQL before running')
        require(re.fullmatch(r'jdbc:postgresql://(?:127\.0\.0\.1|localhost):[0-9]+/[A-Za-z0-9_]+', url), 'Explicit loopback DB_URL required')
        require(url.rsplit('/', 1)[1] not in ('vietlineage', 'postgres', 'template0', 'template1'), 'Refuse default/system DB names')
        require(env.get('DB_USER') and 'DB_PASS' in env, 'Explicit DB_USER/DB_PASS required')
        for prop, other in [('SPRING_DATASOURCE_URL', 'DB_URL'), ('SPRING_DATASOURCE_USERNAME', 'DB_USER'), ('SPRING_DATASOURCE_PASSWORD', 'DB_PASS')]:
            require(prop not in env or env[prop] == env[other], f'Conflicting {prop}')
        env['SPRING_PROFILES_ACTIVE'] = 'postgres'
        args += ['-Dspring.profiles.active=postgres']
        if kind == 'postgres-heritage':
            args += ['-Dheritage.pg.enabled=true']
        if kind == 'postgres-startup':
            # Do not run migrations during the read-only startup check. This mode expects a
            # compatible prepared schema with no Flyway history, as the historical test requires.
            args += ['-Dvietlineage.schema.startup.verify=true', '-Dspring.flyway.enabled=false']
    else:
        require(not any(env.get(k) for k in ('DB_URL', 'SPRING_DATASOURCE_URL', 'SPRING_DATASOURCE_USERNAME', 'SPRING_DATASOURCE_PASSWORD')), 'Clear DB overrides before H2')
        env['SPRING_PROFILES_ACTIVE'] = 'default'
        args += ['-Dspring.profiles.active=default']
        if kind == 'h2':
            args += ['-DexcludedGroups=postgres-concurrency']
        if kind == 'browser':
            root = Path(env.get('VL_COVERAGE_FE_ROOT', '')).resolve()
            require((root / 'tests/support/donation-sandbox-live.mjs').is_file(), 'Set VL_COVERAGE_FE_ROOT to prepared FE checkout')
            args += ['-Ddonation.sandbox.browser=true', f'-Ddonation.sandbox.fe-root={root}']
            (REPO / 'target').mkdir(exist_ok=True)  # existing browser test hardcodes this log path
    if item.get('tests'):
        args += ['-Dtest=' + item['tests']]
    return env, args


def run_group(run, name):
    manifest = load(run / 'manifest.json')
    stable(run, manifest)
    item = next((x for x in manifest['plan'] if x['name'] == name), None)
    require(item is not None, 'Group not in frozen plan')
    env, selector = group_env(item)
    out = run / 'groups' / name
    out.mkdir()  # refuse retries/reuse; a failed attempt requires a fresh run
    evidence = {'runId': manifest['runId'], 'baseSha': manifest['baseSha'], 'classSha256': manifest['classSha256'], 'group': item, 'state': 'RUNNING'}
    save(out / 'group.json', evidence)
    args = [f'-Dvietlineage.coverage.data={out / "jacoco.exec"}',
            f'-Dvietlineage.coverage.report={out / "report"}', f'-Dvietlineage.test.reports={out / "surefire"}', *selector]
    mvn(run, out / 'test.log', *args, 'jacoco:prepare-agent@prepare-agent', 'surefire:test', env=env)
    counts, report_hashes = test_results(out / 'surefire', item['minTests'], item.get('tests'))
    exec_sha = exec_hash(out / 'jacoco.exec')
    mvn(run, out / 'report.log', *args, 'jacoco:report@report', env=env)
    metrics, classes = report_data(out / 'report/jacoco.xml')
    require((out / 'report/index.html').stat().st_size > 0, 'Empty HTML')
    if item['kind'] == 'h2':
        require(metrics['LINE']['covered'] > 0 and metrics['BRANCH']['covered'] > 0, 'H2 has no coverage evidence')
    stable(run, manifest)
    evidence.update(state='PASS', counts=counts, reports=report_hashes, execSha256=exec_sha,
                    xmlSha256=digest(out / 'report/jacoco.xml'), metrics=metrics, classCount=len(classes))
    save(out / 'group.json', evidence)


def finish(run):
    manifest = load(run / 'manifest.json')
    stable(run, manifest)
    expected = {x['name'] for x in manifest['plan']}
    require({p.name for p in (run / 'groups').iterdir()} == expected, 'Missing/unexpected group directories')
    common = None
    summaries = []
    for item in manifest['plan']:
        out = run / 'groups' / item['name']
        evidence = load(out / 'group.json')
        require(evidence['state'] == 'PASS' and evidence['runId'] == manifest['runId'] and evidence['baseSha'] == manifest['baseSha']
                and evidence['classSha256'] == manifest['classSha256'] and evidence['group'] == item, 'Group provenance mismatch')
        counts, hashes = test_results(out / 'surefire', item['minTests'], item.get('tests'))
        require(counts == evidence['counts'] and hashes == evidence['reports'], 'Surefire artifacts changed')
        require(exec_hash(out / 'jacoco.exec') == evidence['execSha256'], 'Execution data changed')
        require(digest(out / 'report/jacoco.xml') == evidence['xmlSha256'], 'JaCoCo XML changed')
        metrics, classes = report_data(out / 'report/jacoco.xml')
        inventory = (classes, {k: v['total'] for k, v in metrics.items()})
        require(common is None or inventory == common, 'Coverage scope/denominator differs between groups')
        common = inventory
        summaries.append(evidence)
    merged = run / 'merged'
    merged.mkdir()
    args = [f'-Dvietlineage.coverage.groups={run / "groups"}', f'-Dvietlineage.coverage.data={merged / "jacoco.exec"}',
            f'-Dvietlineage.coverage.report={merged / "report"}']
    mvn(run, merged / 'merge.log', *args, 'jacoco:merge@merge-coverage')
    exec_sha = exec_hash(merged / 'jacoco.exec')
    mvn(run, merged / 'report.log', *args, 'jacoco:report@report')
    metrics, classes = report_data(merged / 'report/jacoco.xml')
    require((classes, {k: v['total'] for k, v in metrics.items()}) == common, 'Merged scope changed')
    for key, v in metrics.items():
        require(v['covered'] >= max(g['metrics'][key]['covered'] for g in summaries), 'Merged coverage lost evidence')
    require(digest(merged / 'report/index.html'), 'Missing HTML')
    stable(run, manifest)
    manifest.update(groups=summaries, merged={'execSha256': exec_sha, 'xmlSha256': digest(merged / 'report/jacoco.xml'), 'metrics': metrics}, state='BASELINE_MEASURED' if manifest['mode'] == 'baseline' else 'GATE_PENDING')
    save(run / 'manifest.json', manifest)
    if manifest['mode'] == 'acceptance':
        try:
            mvn(run, merged / 'gate.log', *args, '-Dvietlineage.coverage.check.skip=false', 'jacoco:check@check')
            require(all(v['covered'] * 100 >= v['total'] * 90 for v in metrics.values()), 'Coverage below 90%')
        except Exception:
            manifest['state'] = 'GATE_FAILED'
            save(run / 'manifest.json', manifest)
            raise
        manifest['state'] = 'DECLARED_SCOPE_GATE_PASS'
        save(run / 'manifest.json', manifest)
    print(json.dumps(manifest['merged']['metrics'], indent=2))
    print(manifest['state'], run / 'manifest.json')


def main():
    parser = argparse.ArgumentParser()
    commands = parser.add_subparsers(dest='command', required=True)
    p = commands.add_parser('init')
    p.add_argument('run', type=Path)
    p.add_argument('--mode', choices=['baseline', 'acceptance'], required=True)
    p.add_argument('--plan', type=Path, required=True)
    p.add_argument('--expected-sha')
    p = commands.add_parser('group')
    p.add_argument('run', type=Path)
    p.add_argument('name')
    p = commands.add_parser('finish')
    p.add_argument('run', type=Path)
    args = parser.parse_args()
    run = args.run.resolve()
    if args.command == 'init':
        init(run, args.mode, args.plan, args.expected_sha)
    elif args.command == 'group':
        run_group(run, args.name)
    else:
        finish(run)


if __name__ == '__main__':
    try:
        main()
    except Exception as error:
        print(f'Coverage workflow stopped: {error}', file=sys.stderr)
        sys.exit(1)
