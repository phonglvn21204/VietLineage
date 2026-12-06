-- Preserve existing periods and frozen campaign terms. New plan revisions update existing items.
ALTER TABLE event_finance_plans
    ADD COLUMN collection_closes_at timestamp(6),
    ADD COLUMN collection_closed_at timestamp(6),
    ADD COLUMN collection_close_mode varchar(8),
    ADD CONSTRAINT ck_finance_collection_audit CHECK (
        (collection_closed_at IS NULL AND collection_close_mode IS NULL)
        OR (collection_closed_at IS NOT NULL AND collection_close_mode IS NOT NULL
            AND collection_close_mode IN ('AUTO', 'MANUAL') AND state IN ('CLOSED','SETTLED')));
ALTER TABLE event_finance_commands ALTER COLUMN actor_id DROP NOT NULL;
ALTER TABLE event_finance_commands ADD COLUMN budget_change_json text;
CREATE UNIQUE INDEX uk_finance_auto_close_command ON event_finance_commands(plan_id)
    WHERE operation LIKE 'PLAN_AUTO_CLOSE:%';
ALTER TABLE donation_campaigns ADD COLUMN auto_closed_cutoff timestamp(6);
ALTER TABLE donation_campaigns ADD CONSTRAINT ck_campaign_auto_close_time CHECK (
    auto_closed_cutoff IS NULL OR (closed_at IS NOT NULL AND auto_closed_cutoff <= closed_at
        AND status IN ('CLOSED','CANCELLED') AND closed_by_id IS NULL));
ALTER TABLE donation_campaigns DROP CONSTRAINT ck_donation_campaign_audit;
ALTER TABLE donation_campaigns ADD constraint ck_donation_campaign_audit check (
        ((opened_at is null and opened_by_id is null) or (opened_at is not null and opened_by_id is not null))
        and ((closed_at is null and closed_by_id is null)
            or (closed_at is not null and opened_at is not null
                and ((closed_by_id is not null and auto_closed_cutoff is null)
                  or (closed_by_id is null and auto_closed_cutoff is not null and auto_closed_cutoff <= closed_at))))
        and ((status = 'DRAFT' and opened_at is null and closed_at is null
              and cancelled_at is null and cancelled_by_id is null and cancel_reason is null)
          or (status = 'OPEN' and opened_at is not null and closed_at is null
              and cancelled_at is null and cancelled_by_id is null and cancel_reason is null)
          or (status = 'CLOSED' and opened_at is not null and closed_at is not null
              and cancelled_at is null and cancelled_by_id is null and cancel_reason is null)
          or (status = 'CANCELLED' and cancelled_at is not null and cancelled_by_id is not null
              and cancel_reason is not null and length(trim(cancel_reason)) > 0))
    );

CREATE OR REPLACE FUNCTION vl_event_finance_guard() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE p event_finance_plans%ROWTYPE; event_clan bigint; current_owner bigint; linked_plan bigint; plan_state text;
BEGIN
 IF TG_TABLE_NAME IN ('event_finance_entries','event_finance_commands') AND TG_OP<>'INSERT' THEN
  RAISE EXCEPTION 'Financial history is immutable' USING ERRCODE='23514';
 END IF;
 IF TG_TABLE_NAME='event_finance_plans' THEN
  IF TG_OP='DELETE' THEN RAISE EXCEPTION 'Financial plans cannot be deleted' USING ERRCODE='23514'; END IF;
  SELECT clan_id INTO event_clan FROM events WHERE id=NEW.event_id;
  SELECT owner_id INTO current_owner FROM clans WHERE id=NEW.clan_id FOR UPDATE;
  IF event_clan IS DISTINCT FROM NEW.clan_id THEN RAISE EXCEPTION 'Invalid plan scope' USING ERRCODE='23514'; END IF;
  IF TG_OP='INSERT' THEN
   IF NEW.state<>'DRAFT' OR NEW.created_by_id IS DISTINCT FROM current_owner THEN
    RAISE EXCEPTION 'Invalid plan creator' USING ERRCODE='23514';
   END IF;
  ELSE
   IF OLD.state='SETTLED' OR NEW.event_id<>OLD.event_id OR NEW.clan_id<>OLD.clan_id
    OR NEW.created_by_id<>OLD.created_by_id OR NEW.created_at<>OLD.created_at THEN
    RAISE EXCEPTION 'Plan identity or settlement is immutable' USING ERRCODE='23514';
   END IF;
   IF OLD.state<>'DRAFT' AND (NEW.name<>OLD.name OR NEW.purpose<>OLD.purpose
    OR NEW.environment<>OLD.environment
    OR NEW.approved_by_id IS DISTINCT FROM OLD.approved_by_id OR NEW.approved_at IS DISTINCT FROM OLD.approved_at) THEN
    RAISE EXCEPTION 'Approved budget is immutable' USING ERRCODE='23514';
   END IF;
   IF OLD.state<>'DRAFT' AND
    (NEW.budget_total<>OLD.budget_total OR NEW.budget_revision<>OLD.budget_revision) AND
    (NEW.budget_revision<>OLD.budget_revision+1 OR NEW.state<>OLD.state) THEN
    RAISE EXCEPTION 'Budget amendments require a new revision' USING ERRCODE='23514';
   END IF;
   IF OLD.state IN ('CLOSED','SETTLED') AND
    ROW(NEW.collection_closes_at, NEW.collection_closed_at, NEW.collection_close_mode)
     IS DISTINCT FROM ROW(OLD.collection_closes_at, OLD.collection_closed_at, OLD.collection_close_mode) THEN
    RAISE EXCEPTION 'Collection closure is immutable' USING ERRCODE='23514';
   END IF;
   IF OLD.state<>NEW.state AND NOT (
    (OLD.state='DRAFT' AND NEW.state='APPROVED') OR (OLD.state='APPROVED' AND NEW.state='FUNDRAISING')
    OR (OLD.state='FUNDRAISING' AND NEW.state='CLOSED') OR (OLD.state='CLOSED' AND NEW.state='SETTLED')) THEN
    RAISE EXCEPTION 'Invalid financial plan transition' USING ERRCODE='23514';
   END IF;
   IF NEW.state='APPROVED' AND OLD.state<>'APPROVED' AND NEW.approved_by_id IS DISTINCT FROM current_owner THEN
    RAISE EXCEPTION 'Invalid budget approval' USING ERRCODE='23514';
   END IF;
   IF NEW.state='SETTLED' AND NEW.settled_by_id IS DISTINCT FROM current_owner THEN
    RAISE EXCEPTION 'Invalid settlement actor' USING ERRCODE='23514';
   END IF;
  END IF;
  RETURN NEW;
 END IF;
 linked_plan := CASE WHEN TG_OP='DELETE' THEN OLD.plan_id ELSE NEW.plan_id END;
 SELECT * INTO STRICT p FROM event_finance_plans WHERE id=linked_plan;
 SELECT owner_id INTO current_owner FROM clans WHERE id=p.clan_id FOR UPDATE;
 IF TG_TABLE_NAME='event_budget_items' THEN
  IF TG_OP='DELETE' THEN
   IF p.state<>'DRAFT' THEN RAISE EXCEPTION 'Approved budget cannot be deleted' USING ERRCODE='23514'; END IF;
   RETURN OLD;
  END IF;
  IF p.state='SETTLED' OR (TG_OP='INSERT' AND p.state<>'DRAFT') THEN
   RAISE EXCEPTION 'Budget cannot be changed' USING ERRCODE='23514';
  END IF;
  IF TG_OP='UPDATE' AND (NEW.plan_id<>OLD.plan_id OR NEW.created_at<>OLD.created_at
   OR (p.state<>'DRAFT' AND (NEW.sort_order<>OLD.sort_order OR NEW.name<>OLD.name
   OR NEW.description IS DISTINCT FROM OLD.description OR NEW.assignee_id IS DISTINCT FROM OLD.assignee_id))) THEN
   RAISE EXCEPTION 'Approved budget terms are immutable' USING ERRCODE='23514';
  END IF;
  RETURN NEW;
 END IF;
 IF TG_OP='DELETE' THEN
  RAISE EXCEPTION 'Financial evidence or settlement is immutable' USING ERRCODE='23514';
 END IF;
 IF p.state='SETTLED' THEN
  IF TG_TABLE_NAME<>'event_finance_commands' THEN
   RAISE EXCEPTION 'Settlement is immutable' USING ERRCODE='23514';
  END IF;
  IF NEW.operation<>('PLAN_SETTLE:'||p.id) OR NEW.resource_id<>p.id
   OR (NEW.response_json::jsonb->>'state') IS DISTINCT FROM 'SETTLED' THEN
   RAISE EXCEPTION 'Only the final settlement audit may be appended' USING ERRCODE='23514';
  END IF;
 END IF;
 IF TG_TABLE_NAME='event_cash_contributions' THEN
  IF NEW.clan_id<>p.clan_id OR NEW.received_at>(now() AT TIME ZONE 'Asia/Ho_Chi_Minh') THEN
   RAISE EXCEPTION 'Invalid cash scope or time' USING ERRCODE='23514';
  END IF;
  IF TG_OP='INSERT' THEN
   IF p.state<>'FUNDRAISING' OR NEW.state<>'PENDING' OR NEW.refunded_amount<>0
    OR NEW.recorded_by_id IS DISTINCT FROM current_owner
    OR NOT EXISTS(SELECT 1 FROM users u WHERE u.id=NEW.donor_id AND u.status='ACTIVE'
     AND (u.id=current_owner OR EXISTS(SELECT 1 FROM clan_memberships m WHERE m.user_id=u.id AND m.clan_id=p.clan_id AND m.status='ACTIVE')))
    OR NOT EXISTS(SELECT 1 FROM users u WHERE u.id=NEW.collected_by_id AND u.status='ACTIVE'
     AND (u.id=current_owner OR EXISTS(SELECT 1 FROM clan_memberships m WHERE m.user_id=u.id AND m.clan_id=p.clan_id AND m.status='ACTIVE'))) THEN
    RAISE EXCEPTION 'Invalid cash declaration' USING ERRCODE='23514';
   END IF;
  ELSE
   IF NEW.plan_id<>OLD.plan_id OR NEW.clan_id<>OLD.clan_id OR NEW.donor_id<>OLD.donor_id
    OR NEW.collected_by_id<>OLD.collected_by_id OR NEW.recorded_by_id<>OLD.recorded_by_id
    OR NEW.receipt_number<>OLD.receipt_number OR NEW.amount<>OLD.amount OR NEW.received_at<>OLD.received_at
    OR NEW.note<>OLD.note OR NEW.created_at<>OLD.created_at OR NEW.refunded_amount<OLD.refunded_amount
    OR (OLD.state<>NEW.state AND NOT (OLD.state='PENDING' AND NEW.state IN ('CONFIRMED','REJECTED')))
    OR (OLD.state='CONFIRMED' AND (NEW.confirmed_by_id IS DISTINCT FROM OLD.confirmed_by_id OR NEW.confirmed_at IS DISTINCT FROM OLD.confirmed_at)) THEN
    RAISE EXCEPTION 'Cash receipt terms are immutable' USING ERRCODE='23514';
   END IF;
   IF OLD.state='PENDING' AND NEW.state='CONFIRMED' AND NEW.confirmed_by_id IS DISTINCT FROM current_owner THEN
    RAISE EXCEPTION 'Invalid cash confirmation actor' USING ERRCODE='23514';
   END IF;
  END IF;
 ELSIF TG_TABLE_NAME='event_expenses' THEN
  IF TG_OP='INSERT' THEN
   IF p.state NOT IN ('FUNDRAISING','CLOSED') OR NEW.state<>'DRAFT' OR NEW.returned_amount<>0 OR NEW.created_by_id IS DISTINCT FROM current_owner THEN
    RAISE EXCEPTION 'Invalid expense declaration' USING ERRCODE='23514';
   END IF;
  ELSE
   IF NEW.plan_id<>OLD.plan_id OR NEW.created_by_id<>OLD.created_by_id OR NEW.created_at<>OLD.created_at
    OR NEW.returned_amount<OLD.returned_amount
    OR (OLD.state NOT IN ('DRAFT','REJECTED') AND (NEW.budget_item_id<>OLD.budget_item_id
     OR NEW.description<>OLD.description OR NEW.payee<>OLD.payee OR NEW.method<>OLD.method OR NEW.amount<>OLD.amount))
    OR (OLD.state='PAID' AND (NEW.paid_by_id IS DISTINCT FROM OLD.paid_by_id OR NEW.paid_at IS DISTINCT FROM OLD.paid_at
     OR NEW.payment_reference IS DISTINCT FROM OLD.payment_reference))
    OR (NEW.state<>OLD.state AND NOT (
      (OLD.state='DRAFT' AND NEW.state IN ('SUBMITTED','CANCELLED'))
      OR (OLD.state='SUBMITTED' AND NEW.state IN ('APPROVED','REJECTED','CANCELLED'))
      OR (OLD.state='REJECTED' AND NEW.state IN ('DRAFT','CANCELLED'))
      OR (OLD.state='APPROVED' AND NEW.state IN ('PAID','CANCELLED')))) THEN
    RAISE EXCEPTION 'Invalid expense transition or immutable terms' USING ERRCODE='23514';
   END IF;
   IF NEW.state='APPROVED' AND OLD.state<>'APPROVED' AND NEW.approved_by_id IS DISTINCT FROM current_owner THEN
    RAISE EXCEPTION 'Invalid expense approver' USING ERRCODE='23514';
   END IF;
   IF NEW.state='PAID' AND OLD.state<>'PAID' AND NEW.paid_by_id IS DISTINCT FROM current_owner THEN
    RAISE EXCEPTION 'Invalid payment recorder' USING ERRCODE='23514';
   END IF;
  END IF;
 ELSIF TG_TABLE_NAME='event_finance_proof_uploads' THEN
  IF TG_OP='INSERT' THEN
   IF NEW.state<>'PENDING' OR NEW.actor_id IS DISTINCT FROM current_owner
    OR NEW.pending_key !~ ('^private/event-finance/pending/'||p.id||'/[0-9a-f-]{36}$') THEN
    RAISE EXCEPTION 'Invalid proof reservation' USING ERRCODE='23514';
   END IF;
  ELSE
   IF OLD.state='READY' OR NEW.plan_id<>OLD.plan_id OR NEW.actor_id<>OLD.actor_id
    OR NEW.cash_contribution_id IS DISTINCT FROM OLD.cash_contribution_id OR NEW.expense_id IS DISTINCT FROM OLD.expense_id
    OR NEW.purpose<>OLD.purpose OR NEW.mime<>OLD.mime OR NEW.size_bytes<>OLD.size_bytes OR NEW.target_version<>OLD.target_version
    OR NEW.pending_key<>OLD.pending_key OR NEW.expires_at<>OLD.expires_at OR NEW.created_at<>OLD.created_at THEN
    RAISE EXCEPTION 'Proof identity is immutable' USING ERRCODE='23514';
   END IF;
   IF NEW.state='READY' AND (OLD.state<>'VERIFYING' OR NEW.sealed_key !~ ('^private/event-finance/sealed/'||p.id||'/[0-9a-f-]{36}$')) THEN
    RAISE EXCEPTION 'Invalid sealed financial proof' USING ERRCODE='23514';
   END IF;
  END IF;
 ELSIF TG_TABLE_NAME='event_finance_commands' THEN
  IF NEW.clan_id<>p.clan_id OR (
   NEW.operation=('PLAN_AUTO_CLOSE:'||p.id) AND
   (NEW.actor_id IS NOT NULL OR p.state<>'CLOSED' OR p.collection_close_mode IS DISTINCT FROM 'AUTO'
    OR NEW.resource_id<>p.id)
  ) OR (NEW.operation<>('PLAN_AUTO_CLOSE:'||p.id) AND
   (NEW.actor_id IS NULL OR NEW.actor_id IS DISTINCT FROM current_owner)) THEN
   RAISE EXCEPTION 'Invalid financial command actor' USING ERRCODE='23514';
  END IF;
 END IF;
 RETURN NEW;
END $$;

create or replace function donation_guard_campaign() returns trigger language plpgsql as $$
begin
    if new.clan_id is distinct from old.clan_id then
        raise exception using errcode = '23514', constraint = 'ck_campaign_scope_immutable',
            message = 'Campaign scope is immutable';
    end if;
    if not (new.status = old.status or (old.status = 'DRAFT' and new.status in ('OPEN','CANCELLED'))
        or (old.status = 'OPEN' and new.status in ('CLOSED','CANCELLED'))
        or (old.status = 'CLOSED' and new.status = 'CANCELLED')) then
        raise exception using errcode = '23514', constraint = 'ck_campaign_transition',
            message = 'Campaign transition is not allowed';
    end if;
    if old.status <> 'DRAFT' and row(new.event_id, new.fund_account_version_id, new.name, new.purpose,
        new.cancellation_rules, new.currency, new.target_amount, new.opens_at, new.closes_at,
        new.opened_at, new.opened_by_id) is distinct from row(old.event_id, old.fund_account_version_id,
        old.name, old.purpose, old.cancellation_rules, old.currency, old.target_amount, old.opens_at,
        old.closes_at, old.opened_at, old.opened_by_id) then
        raise exception using errcode = '23514', constraint = 'ck_campaign_frozen_terms',
            message = 'Published campaign terms are immutable';
    end if;
    if old.status in ('CLOSED','CANCELLED') and row(new.closed_at, new.closed_by_id, new.auto_closed_cutoff)
        is distinct from row(old.closed_at, old.closed_by_id, old.auto_closed_cutoff) then
        raise exception using errcode = '23514', constraint = 'ck_campaign_frozen_terms',
            message = 'Campaign closing audit is immutable';
    end if;
    if old.status = 'CANCELLED' and row(new.cancelled_at, new.cancelled_by_id, new.cancel_reason)
        is distinct from row(old.cancelled_at, old.cancelled_by_id, old.cancel_reason) then
        raise exception using errcode = '23514', constraint = 'ck_campaign_frozen_terms',
            message = 'Campaign cancellation audit is immutable';
    end if;
    return new;
end;
$$;

-- A live budget revision and its immutable history must commit in the same transaction.
CREATE FUNCTION vl_event_budget_amendment_audit() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE p event_finance_plans%ROWTYPE;
BEGIN
 IF TG_TABLE_NAME='event_finance_plans' THEN
  IF OLD.state='DRAFT' OR NEW.budget_revision=OLD.budget_revision THEN RETURN NULL; END IF;
  IF NOT EXISTS (SELECT 1 FROM event_finance_commands c WHERE c.plan_id=NEW.id
    AND c.operation='PLAN_REVISE_BUDGET:'||NEW.id AND c.xmin=pg_current_xact_id()::xid
    AND (c.budget_change_json::jsonb->>'oldRevision')::integer=OLD.budget_revision
    AND (c.budget_change_json::jsonb->>'newRevision')::integer=NEW.budget_revision
    AND (c.budget_change_json::jsonb->>'oldTotal')::numeric=OLD.budget_total
    AND (c.budget_change_json::jsonb->>'newTotal')::numeric=NEW.budget_total) THEN
   RAISE EXCEPTION 'Budget revision requires an audit record' USING ERRCODE='23514';
  END IF;
 ELSE
  SELECT * INTO p FROM event_finance_plans WHERE id=NEW.plan_id;
  IF p.state='DRAFT' OR ROW(NEW.quantity, NEW.unit_cost, NEW.planned_amount)
     IS NOT DISTINCT FROM ROW(OLD.quantity, OLD.unit_cost, OLD.planned_amount) THEN RETURN NULL; END IF;
  IF NOT EXISTS (SELECT 1 FROM event_finance_commands c
    CROSS JOIN LATERAL jsonb_array_elements(c.budget_change_json::jsonb->'items') item
    WHERE c.plan_id=p.id AND c.operation='PLAN_REVISE_BUDGET:'||p.id
      AND c.xmin=pg_current_xact_id()::xid
      AND (c.budget_change_json::jsonb->>'newRevision')::integer=p.budget_revision
      AND (item->>'id')::bigint=NEW.id
      AND (item->>'oldQuantity')::bigint=OLD.quantity AND (item->>'newQuantity')::bigint=NEW.quantity
      AND (item->>'oldUnitCost')::numeric=OLD.unit_cost AND (item->>'newUnitCost')::numeric=NEW.unit_cost) THEN
   RAISE EXCEPTION 'Budget item amendment requires an audit record' USING ERRCODE='23514';
  END IF;
 END IF;
 RETURN NULL;
END $$;
CREATE CONSTRAINT TRIGGER trg_finance_revision_audit AFTER UPDATE ON event_finance_plans
    DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION vl_event_budget_amendment_audit();
CREATE CONSTRAINT TRIGGER trg_finance_item_amendment_audit AFTER UPDATE ON event_budget_items
    DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION vl_event_budget_amendment_audit();
