-- Appending to an approved plan is permitted only as an audited budget revision.
-- Keep the previous guard for updates and deletes of existing items.
DROP TRIGGER trg_finance_budget_guard ON event_budget_items;
CREATE TRIGGER trg_finance_budget_guard BEFORE UPDATE OR DELETE ON event_budget_items
    FOR EACH ROW EXECUTE FUNCTION vl_event_finance_guard();

CREATE FUNCTION vl_event_budget_insert_guard() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE plan_state varchar;
BEGIN
    PERFORM c.id FROM event_finance_plans p JOIN clans c ON c.id=p.clan_id
        WHERE p.id=NEW.plan_id FOR UPDATE OF c;
    SELECT state INTO STRICT plan_state FROM event_finance_plans WHERE id=NEW.plan_id;
    IF plan_state='SETTLED' OR (plan_state<>'DRAFT' AND (
        NEW.work_state<>'TODO' OR NEW.work_updated_by_id IS NOT NULL
    )) THEN
        RAISE EXCEPTION 'Invalid new budget item' USING ERRCODE='23514';
    END IF;
    RETURN NEW;
END $$;

CREATE TRIGGER trg_finance_budget_insert_guard BEFORE INSERT ON event_budget_items
    FOR EACH ROW EXECUTE FUNCTION vl_event_budget_insert_guard();

-- The WHEN clause is evaluated at insertion, before the transaction can approve a draft.
CREATE FUNCTION vl_event_budget_insert_requires_audit(target_plan bigint)
    RETURNS boolean LANGUAGE sql STABLE AS $$
    SELECT state<>'DRAFT' FROM event_finance_plans WHERE id=target_plan;
$$;

CREATE FUNCTION vl_event_budget_append_audit() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM event_finance_plans p
        JOIN clans clan ON clan.id=p.clan_id
        JOIN event_finance_commands c ON c.plan_id=p.id
        CROSS JOIN LATERAL jsonb_array_elements(c.budget_change_json::jsonb->'items') item
        WHERE p.id=NEW.plan_id AND p.xmin=pg_current_xact_id()::xid
          AND c.xmin=pg_current_xact_id()::xid
          AND c.operation='PLAN_REVISE_BUDGET:'||p.id AND c.actor_id=clan.owner_id
          AND (c.budget_change_json::jsonb->>'oldRevision')::integer=p.budget_revision-1
          AND (c.budget_change_json::jsonb->>'newRevision')::integer=p.budget_revision
          AND (c.budget_change_json::jsonb->>'newTotal')::numeric=p.budget_total
          AND (item->>'id')::bigint=NEW.id AND item->>'name'=NEW.name
          AND (item->>'oldQuantity')::bigint=0 AND (item->>'newQuantity')::bigint=NEW.quantity
          AND (item->>'oldUnitCost')::numeric=0 AND (item->>'newUnitCost')::numeric=NEW.unit_cost
          AND (item->>'oldPlannedAmount')::numeric=0
          AND (item->>'newPlannedAmount')::numeric=NEW.planned_amount
    ) THEN
        RAISE EXCEPTION 'New budget item requires an audit record' USING ERRCODE='23514';
    END IF;
    RETURN NULL;
END $$;

CREATE CONSTRAINT TRIGGER trg_finance_budget_append_audit AFTER INSERT ON event_budget_items
    DEFERRABLE INITIALLY DEFERRED FOR EACH ROW
    WHEN (vl_event_budget_insert_requires_audit(NEW.plan_id))
    EXECUTE FUNCTION vl_event_budget_append_audit();
