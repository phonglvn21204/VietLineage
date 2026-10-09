-- Synthetic fixture for a disposable database running main 65f8d77. Never apply to a user database.
DO $$ DECLARE owner_id bigint; clan_id bigint; first_tree bigint; other_tree bigint; first_member bigint; second_member bigint; foreign_member bigint;
BEGIN
  INSERT INTO users(email,password_hash,full_name,status,created_at,updated_at) VALUES ('upgrade-fixture@example.test','unused-test-hash','Migration fixture','ACTIVE',now(),now()) RETURNING id INTO owner_id;
  INSERT INTO clans(name,code,owner_id,created_at,updated_at) VALUES ('Migration fixture','UPGRADE_TEST_ONLY',owner_id,now(),now()) RETURNING id INTO clan_id;
  INSERT INTO family_trees(clan_id,name,created_at,updated_at) VALUES (clan_id,'Migration first',now(),now()) RETURNING id INTO first_tree;
  INSERT INTO family_trees(clan_id,name,created_at,updated_at) VALUES (clan_id,'Migration other',now(),now()) RETURNING id INTO other_tree;
  INSERT INTO family_members(family_tree_id,user_id,full_name,date_of_birth,hometown,created_at,updated_at) VALUES (first_tree,owner_id,'Đỗ Ánh',date '1900-01-02','Đắk Lắk',now(),now()) RETURNING id INTO first_member;
  INSERT INTO family_members(family_tree_id,full_name,date_of_death,created_at,updated_at) VALUES (first_tree,'Người mất không rõ ngày sinh',date '1980-05-06',now(),now()) RETURNING id INTO second_member;
  INSERT INTO family_members(family_tree_id,full_name,created_at,updated_at) VALUES (other_tree,'Foreign fixture',now(),now()) RETURNING id INTO foreign_member;
  INSERT INTO family_relationships(from_member_id,to_member_id,relationship_type,description,created_at,updated_at) VALUES
    (first_member,second_member,'PARENT_CHILD','Legacy direction not yet approved',now(),now()),
    (second_member,first_member,'ADOPTIVE_CHILD','Legacy adoptive direction unknown',now(),now()),
    (first_member,foreign_member,'SPOUSE','Cross-tree legacy statement',now(),now()),
    (first_member,first_member,'SIBLING','Invalid self statement retained for review',now(),now());
  INSERT INTO source_evidences(family_member_id,title,description,source_type,file_url,created_at,updated_at) VALUES (first_member,'Legacy source','Preserve this source','legacy','https://example.test/legacy-file.pdf',now(),now());
  INSERT INTO change_proposals(family_tree_id,proposer_id,title,payload_json,status,created_at,updated_at) VALUES (first_tree,owner_id,'Legacy JSON is not a command','{"userId":123}','PENDING',now(),now());
END $$;
