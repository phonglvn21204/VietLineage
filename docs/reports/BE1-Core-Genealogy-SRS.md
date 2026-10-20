# CAPSTONE PROJECT REPORT

## Report 3 – Software Requirement Specification

**VIETLINEAGE**

**BE 1 – CORE GENEALOGY**

Responsible team member: **Lê Quang Hùng**

Family Tree · Member · Relationship · Kinship Resolver · Change Request · Life Events · Audit History

Document version: 1.1

Hanoi, October 2026

<!-- pagebreak -->
# I. Record of Changes

| Date | Type | Responsible person | Change description |
|---|---|---|---|
| 17 Oct 2026 | A | Lê Quang Hùng | Specify the seven Core Genealogy features, use cases, data model, APIs, validation and acceptance tests. |
| 17 Oct 2026 | M | Lê Quang Hùng | Produce the English report and align actors with CLAN_ADMINISTRATOR, CLAN_MANAGER and CLAN_MEMBER in the current source. |

A: Added; M: Modified; D: Deleted. These dates identify document revisions, not completion dates for every implementation requirement.

**Purpose.** This specification defines the BE 1 scope of VietLineage and provides a shared reference for backend development, frontend integration and acceptance testing. Requirements describe the required product behavior. Section 5.7 distinguishes existing implementation from the remaining work.

**BE 1 responsibility.** Lê Quang Hùng is responsible for the genealogy data model, business APIs, relationship validation and cycle detection, kinship calculation and forms of address, change approval, member life events and change history, together with unit tests and integration tests.

**Team dependencies.** Account services provide authenticated identity. Clan services provide ownership, roles and membership status. The frontend presents trees, forms and results. Storage services hold supporting evidence. Interface contracts and errors must be agreed before integration.

**Authorization baseline.** The current role codes are CLAN_ADMINISTRATOR, CLAN_MANAGER and CLAN_MEMBER. Genealogy write permission is still granted by the persisted clan.owner_id, rather than a role code alone. This distinction applies throughout the specification; introducing delegated manager write access would require a separate policy and backend change.

<!-- toc -->

<!-- pagebreak -->
# II. Software Requirement Specification

## 1. Product Overview

### 1.1 Background and objectives

VietLineage is a digital genealogy and clan management platform for Vietnamese families. Core Genealogy stores people, the relationships between them and supporting information. A family member record may represent a deceased person, someone without an account or someone whose name and dates are only partially known.

The module allows families to maintain genealogy with controlled changes, identify relationships between two people, obtain forms of address consistent with family settings and trace who changed a record. The underlying model is a directed relationship graph: a visual family tree can contain several ancestral paths and several marriage episodes.

BE 1 must preserve data integrity, prevent invalid relationships, enforce access restrictions and explain inference results. Kinship results are not legal certification of family relationships or marriage eligibility.

### 1.2 Scope and boundaries

| Feature | Business outcome |
|---|---|
| Family Tree | Create, view and edit trees, configure viewing scope and remove trees only when dependencies permit. |
| Member | Manage personal profiles, alternative names, birth/death information, life status and archived records. |
| Relationship | Manage parent–child relationships, partnerships, multiple marriage episodes and evidence status. |
| Kinship Resolver | Determine relationships using accessible data, explain the paths and return forms of address in both directions. |
| Change Request | Submit, inspect, approve, reject or request changes, and apply approved edits atomically. |
| Life Events | Maintain milestones associated with a person and display a timeline that preserves date uncertainty. |
| Audit History | Record the actor, action, affected entity, time and version metadata of changes. |

Registration, authentication, clan membership administration, payments, posts, image restoration and notification delivery are integration dependencies. Branch/subclan management and branch-leader titles are outside BE 1. Lunar-date conversion and automatic death-anniversary reminders are outside the current acceptance scope.

### 1.3 Context Diagram

![Core Genealogy context diagram](assets/context.png)

Users interact through the frontend. BE 1 receives authenticated identity, verifies clan membership and ownership, reads or writes PostgreSQL and returns filtered DTOs. Access to private supporting files is mediated by the storage service after authorization.

<!-- pagebreak -->
## 2. User Requirements

### 2.1 Actors and role definitions

| ID | Actor / role code | Description and effective scope |
|---|---|---|
| ACT-01 | Clan Administrator / CLAN_ADMINISTRATOR | A clan-scoped role. Clan creation assigns this role to the creator and records that user as owner. Another administrator does not automatically become the owner. |
| ACT-02 | Clan Manager / CLAN_MANAGER | A supported clan-scoped role. With ACTIVE membership, a non-owner manager can read permitted genealogy and submit proposals. The current genealogy service does not grant direct edits or approval merely from this role. |
| ACT-03 | Clan Member / CLAN_MEMBER | The default role for an added member when no role is specified. ACTIVE membership permits scoped reads and proposals; it does not grant direct edits. |
| ACT-04 | Clan Owner | An authorization capacity: the authenticated user's ID equals persisted clan.owner_id. This is not a fourth ClanRoleType value. It grants direct genealogy management, approval and audit access. |
| ACT-05 | Proposal Submitter | A contextual actor: the user who submitted a particular proposal. This actor can inspect that proposal while its target remains accessible. |
| ACT-06 | Unauthenticated or out-of-scope user | A person without a valid session, without appropriate clan membership, or with non-ACTIVE membership and no ownership. Protected genealogy is unavailable. |

The three role codes come from ClanRoleType. The role belongs to one clan and is attached to a user through ClanMembership. Membership status is separate: ACTIVE, PENDING, INACTIVE, REMOVED or BANNED. The genealogy read check currently allows the persisted owner or an ACTIVE clan membership; it does not require a particular role code. A clan without a persisted owner fails closed.

**Role versus ownership.** A role assignment does not transfer ownership. A non-owner Clan Administrator or Clan Manager must not bypass the owner check. A linked family profile also does not grant editing authority. User is an account; FamilyMember is a person in the genealogy. A person can exist without an account.

### 2.2 Use Cases

#### 2.2.1 Use Case Diagram

![Core Genealogy use case diagram](assets/usecases.png)

The three clan roles share the reader/proposer capabilities when their memberships are ACTIVE. Owner-only use cases depend on the ownership condition, not the actor's role label. All protected use cases include authentication and scope authorization. Approval includes revalidation and application of changes in a single transaction.

#### 2.2.2 Use Case Descriptions

| ID | Use case | Actor | Expected outcome |
|---|---|---|---|
| UC-01 | Create a family tree | Clan Owner | A tree is created under the correct clan. |
| UC-02 | View and configure a tree | Authorized reader; Owner for configuration | A permitted tree is displayed; the owner edits its information and settings. |
| UC-03 | Delete a family tree | Clan Owner | An unreferenced tree is removed; an in-use tree is retained. |
| UC-04 | Manage a member profile | Clan Owner | A profile is created, updated, archived, restored or deleted when eligible. |
| UC-05 | Search and view members | Authorized reader | Matching accessible people and their permitted details are returned. |
| UC-06 | Manage relationships | Clan Owner | Valid relationship facts and their sources are recorded or revised. |
| UC-07 | View the family graph | Authorized reader | Accessible nodes and edges are displayed with completeness information. |
| UC-08 | Resolve kinship and forms of address | Authorized reader | Relationships, reciprocal forms of address and supporting paths are returned. |
| UC-09 | Submit a change proposal | Owner or ACTIVE clan participant | A PENDING proposal is saved without modifying genealogy. |
| UC-10 | Track a change proposal | Owner or Proposal Submitter | Accessible content, status and review feedback can be inspected. |
| UC-11 | Review a change proposal | Clan Owner | An edit is approved and applied, rejected or returned for changes. |
| UC-12 | Manage life events | Clan Owner | Member milestones are created, edited or removed. |
| UC-13 | View a member timeline | Authorized reader | Permitted milestones are displayed with date precision. |
| UC-14 | View change history | Clan Owner | The actor, action, affected entity and version metadata can be traced. |

“Authorized reader” means the Clan Owner or an ACTIVE participant with one of the clan roles, subject to all applicable visibility restrictions. Ownership remains the deciding condition for direct edits and reviews.

<!-- pagebreak -->
## 3. Functional Requirements

### 3.1 System Functional Overview

#### 3.1.1 Screens Flow

![Proposed screen flow](assets/screens.png)

These screens define frontend integration requirements. The backend supplies APIs, statuses and errors. It must independently enforce permission even if a frontend button is incorrectly displayed or a request is submitted directly.

#### 3.1.2 Screen Descriptions

| ID | Screen | Main information and actions |
|---|---|---|
| SCR-01 | Tree list | Clan filter, pagination, open tree and create tree. |
| SCR-02 | Tree details and graph | Tree name, member search, focus member, depth and incomplete-result warning. |
| SCR-03 | Tree configuration | General information, viewing scope, kinship policy and vocabulary; version-checked save. |
| SCR-04 | Member details / form | Personal information, alternative names, date precision, life status, relationships and events. |
| SCR-05 | Relationship form | Two members, relationship type/role, status, episode, effective dates and source. |
| SCR-06 | Kinship search | Person A/B, BLOOD/FAMILY, date and vocabulary; reciprocal address, relationship and proof. |
| SCR-07 | Proposal list / details | Summary, requested changes, source versions and review controls for the owner. |
| SCR-08 | Timeline / event form | Milestones, date precision, description and visibility. |
| SCR-09 | Change history | Time, actor, action, entity type/ID and old/new version metadata. |

**Functional layout.** Member details include a main profile section and Relationships and Events tabs. Owner controls allow editing and archiving. Kinship results reserve visible space for uncertainty and explanations. Proposal review displays the requested edit alongside current data; stale data is not silently overwritten.

#### 3.1.3 Screen Authorization

The matrix below describes the current genealogy authorization baseline and the same baseline required for new features. “Scoped” means the account, clan, tree and relevant objects must all be accessible. The three role columns describe non-owners; the Owner column takes precedence when ownership is verified.

| Capability | Owner | Administrator | Manager | Member |
|---|---|---|---|---|
| View trees, profiles, search and graph | Yes | Scoped | Scoped | Scoped |
| Resolve kinship | Yes | Scoped | Scoped | Scoped |
| Create/edit/delete trees | Yes | No | No | No |
| Directly edit members, relationships or events | Yes | No | No | No |
| Read RESTRICTED data | Yes | No | No | No |
| Submit proposals | Yes | Scoped | Scoped | Scoped |
| Read proposal details and feedback | Within clan/tree scope | Own proposals, scoped | Own proposals, scoped | Own proposals, scoped |
| Approve/reject/request changes | Yes | No | No | No |
| Read genealogy audit history | Yes | No | No | No |

Administrator, Manager and Member require ACTIVE membership for non-owner access. Unauthenticated/out-of-scope users receive no protected access. A null-owner clan is unavailable. Non-owner PENDING, INACTIVE, REMOVED and BANNED memberships do not satisfy the read gate.

Tree-level visibility and Life Events are additional requirements, not existing permissions already enforced by new fields. They must narrow access consistently across every relevant endpoint. No System Administrator or Guest role is introduced into this module's role model.

#### 3.1.4 Non-Screen Functions

| ID | Backend function | Responsibility |
|---|---|---|
| NSF-01 | Authorization | Verify JWT identity, persisted ownership, membership and object-level access. |
| NSF-02 | Input validation | Check payload shape, allowed fields, enums, dates, URLs and query limits. |
| NSF-03 | Invariant validation | Lock the tree, then check versions, same-tree references, cardinality, duplicates and cycles. |
| NSF-04 | Graph snapshot | Read consistently, filter permissions before traversal and report completeness. |
| NSF-05 | Kinship calculation | Find proofs, classify relationships, evaluate time and select forms of address. |
| NSF-06 | Proposal application | Reuse mutation services and commit or roll back review and changes together. |
| NSF-07 | Audit recording | Store operation metadata within the corresponding business transaction. |

<!-- pagebreak -->
#### 3.1.5 Entity Relationship Diagram

**ERD A – Accounts, clan roles and ownership.** Roles and ownership are separate relationships. A ClanRole belongs to one clan. ClanMembership links a user, clan, role and membership status. The owner reference is the source of direct genealogy write authority.

![Clan role and ownership data model](assets/erd_access.png)

| Entity | Main keys and attributes | Meaning |
|---|---|---|
| User | id | Authenticated account used as owner, participant and operation actor. |
| Clan | id; owner_id → User | Clan containing trees; owner_id can be null in legacy data, which fails closed. |
| ClanRole | id; clan_id; code; name | Clan-scoped role; unique clan_id/code. Supported codes are CLAN_ADMINISTRATOR, CLAN_MANAGER and CLAN_MEMBER. |
| ClanMembership | id; user_id; clan_id; role_id; status | Unique user/clan membership; role reference can be null, while status controls participant access. |

New clan creation records the creator as owner, creates Clan Administrator and Clan Member roles and assigns the creator an ACTIVE administrator membership. CLAN_MANAGER is a supported role code but is not automatically created by that bootstrap. Role assignment must reference a role from the same clan and must not modify owner_id implicitly.

<!-- pagebreak -->
**ERD B – Trees, people and relationships.** The diagram shows core entities and representative attributes. The from/to references point to the same FamilyMember table in different roles. GenealogyDate is an embedded value structure, not an independent table.

![Core genealogy entity relationship diagram](assets/erd_core.png)

| Entity | Main keys and attributes | Meaning |
|---|---|---|
| FamilyTree | id; clan_id; name; description; version; kinship settings | Each tree belongs to one clan; a clan may contain multiple trees. |
| FamilyMember | id; family_tree_id; fullName; lifeStatus; dates; visibility; version | A person in the tree, without a mandatory user account. |
| FamilyRelationship | id; family_tree_id; from_member_id; to_member_id; type; status; episode; version | A relationship fact between two members in the same tree. |
| MemberName | id; member_id; name; type; visibility | An alternative name, searchable only within its visibility scope. |
| SourceEvidence | id; family_member_id; title; sourceType; visibility | A source belonging to one member, optionally attached to relationships. |
| SiblingOrderAssertion | id; parent_id; older_member_id; younger_member_id | Sourced order within a shared-parent group; tree scope is derived through members. |

**Cardinality.** FamilyTree has zero or more members and relationships. Each new valid relationship belongs to a tree and has exactly one from-member and one to-member. Its tree FK remains nullable for legacy data; accepted relationships require a tree. A member may participate in many relationships. SourceEvidence and FamilyRelationship have a many-to-many association through RelationshipEvidence, unique by relationship_id/evidence_id. SiblingOrderAssertion references one parent and two children; it has no separate tree_id column.

<!-- pagebreak -->
**ERD C – Proposals, history and events.** User is an account dependency. Event already exists in module/event; Life Events will build on its related_member_id association and the additional requirements in Section 3.7.

![Proposal, audit and event entity relationship diagram](assets/erd_workflow.png)

| Entity | Associations and main data | Constraints |
|---|---|---|
| ChangeProposal | family_tree_id; proposer_id; action; targetId; payload; status; version | Belongs to one tree and one submitter. Payload is validated data, not executable code. |
| ChangeReview | proposal_id; reviewer_id; decision; comment | Belongs to one proposal; final-review constraints prevent repeated finalization. |
| ModificationHistory | family_tree_id; actor_id; actionType; entityType; entityId; oldValue/newValue | Stores version metadata rather than full personal-data snapshots. entityId is interpreted by entityType. |
| Event | clan_id; related_member_id; organizer_id; location_id; name; description; startTime/endTime | relatedMember is optional in the existing general Event model; a life event must identify a member. |

A tree has many proposals and history entries. A user can submit many proposals and perform many reviews and operations. A member can have many events; an Event has at most one relatedMember. Event directly references Clan; its tree is derived through the member rather than an event.tree_id FK.

**Required data extensions.** FamilyTree needs visibility to support a tree-wide viewing restriction. Life Events need an event type, precision-aware date representation, visibility and version. Existing startTime/endTime remain available for events with precise timestamps. These are design requirements and are not presented as columns already present in the baseline migration.

**Integrity.** Database foreign keys and constraints protect references; services verify scope, permissions, status and cycles under transaction locks. Cascading tree/profile deletion must not erase dependent history. A year-only date must not be converted into a fabricated 1 January date.

<!-- pagebreak -->
### 3.2 Family Tree

#### 3.2.1 Create and view a tree (UC-01, UC-02)

**Trigger and actors.** The Clan Owner selects Create Tree from the clan's tree list. An authorized reader opens a tree. Preconditions are a valid JWT and a clan with a trusted persisted owner.

**FR-FT-01 – Create a tree.** Accept clanId, a name of 2–255 characters, a description of at most 2,000 characters and an avatarUrl of at most 512 characters. Verify ownership for that clan, save the tree and return its identifier and details. The client cannot assign an owner or elevate privileges in the payload.

**FR-FT-02 – Read trees.** Return a clan-scoped list with zero-based page and size from 1 to 100, or an authorized tree detail. A clan without an owner and an out-of-scope caller must not expose genealogy. List results and total counts must use the same authorization predicate.

**Main flow.** Enter information → authenticate and authorize → validate input → persist within a transaction → return HTTP 201 for creation or 200 for reading. Invalid input returns 400; unauthorized operations fail without partial creation.

#### 3.2.2 Edit information and viewing scope (UC-02)

**FR-FT-03 – General information.** The owner can PATCH name, description and avatarUrl with expectedVersion. clanId and owner cannot be reassigned through this endpoint. Omitted fields remain unchanged; null clears only nullable optional fields. Validate the complete merged result before saving. A stale version returns 409.

**FR-FT-04 – Tree-wide visibility.** The required choices are MEMBERS_ONLY and RESTRICTED. MEMBERS_ONLY permits the owner and ACTIVE participants; RESTRICTED permits only the owner. Effective access is the intersection of tree and member/relationship/source/event visibility. Changes must affect detail, list, search, count, graph, kinship and proposal access, not only the tree screen.

**FR-FT-05 – Kinship settings.** The owner updates kinshipPolicy, kinshipVocabulary, kinshipJuniorAddress and term overrides using version-checked settings. The default policy is DESCRIPTIVE; vocabulary choices are NORTHERN/CENTRAL/SOUTHERN; junior-address choices are CHAU/CON. The family selects its vocabulary; it is not inferred from hometown.

FR-FT-03 and FR-FT-04 require implementation. The existing settings endpoint does not already provide general-information editing or tree-level visibility.

#### 3.2.3 Delete a tree (UC-03)

**FR-FT-06 – Dependency-aware deletion.** Only the owner may delete an empty, unreferenced tree. Members, proposals and audit records prevent hard deletion. Success returns 204; a referenced tree returns 409 and remains unchanged. A frontend confirmation does not replace the final backend dependency check.

**Acceptance.** Create under the correct clan; deny outsider reads and non-owner writes; prevent stale updates; preserve trees with audit records. Test tree-wide visibility across all access paths before accepting FR-FT-04.

<!-- pagebreak -->
### 3.3 Member

#### 3.3.1 Create and update a profile (UC-04)

**Trigger and actor.** The Clan Owner selects Add Member or Edit Profile. The service identifies the tree, verifies ownership and locks the tree before genealogy mutations.

**FR-MB-01 – Personal profile.** Store a name of 1–255 characters, gender, hometown, biography, avatar, life status, birth date, death date, death-anniversary date and alternative names. Support one-character names and Vietnamese Unicode. Life status is ALIVE, DECEASED, UNKNOWN or MISSING; missing death information must not imply that a person is alive. Matching names alone must not reject or automatically merge people.

**FR-MB-02 – Incomplete dates.** GenealogyDate preserves calendar, precision, known components, qualifier/range and source text. Populate legacy dateOfBirth/dateOfDeath only for exact Gregorian dates. Preserve lunar dates without automatic conversion. A death anniversary with only a day/month must not imply a year of death.

**FR-MB-03 – Atomic updates.** PATCH requires expectedVersion and an allowed field set. Validate the merged final profile and distinguish omission from null; one invalid field rejects the whole update. Reject a death date demonstrably earlier than birth. Date changes must revalidate affected accepted relationships under the tree lock.

**FR-MB-04 – Privacy and account separation.** MEMBERS_ONLY permits eligible clan participants; RESTRICTED permits only the owner. Alternative names have their own visibility. General CRUD cannot assign userId or use a legacy userId as proof of self-edit authority. Account linking requires a separate consent-based workflow.

**Main flow.** Enter profile → authorize → validate input/date shape → lock and read current state → validate version and relationship invariants → save profile/names → record audit → return the profile. A failed validation must not leave a partial update or a successful-change audit record.

#### 3.3.2 Search and view profiles (UC-05)

**FR-MB-05 – Name search.** Search names and aliases within the tree, with accent-aware and normalized Vietnamese matching including đ/Đ. Rank before pagination. All query tokens must match an appropriate single name or alias. Multiple matching aliases must not duplicate a person. Results, suggestions and counts must share the same access scope.

**FR-MB-06 – Genealogy filters.** Support ancestor/descendant, relationship and generation-distance filters relative to an accessible reference member. Compute generation distance from graph edges rather than relying on manually entered generationLevel. If traversal is limited, mark incompleteness and do not present a scoped count as a complete tree-wide total.

#### 3.3.3 Archive, restore and delete (UC-04)

**FR-MB-07 – Profile lifecycle.** Archive retains the record and references but excludes it from default results. The owner can explicitly include archived profiles. Restore requires expectedVersion and date revalidation; it cannot restore a merged source or a profile whose identifying data has been irreversibly removed. Hard deletion is allowed only without dependent names, relationships, events, evidence, media or other blocking references; otherwise return 409.

**Acceptance.** Preserve unknown dates and deceased people without exact death dates; reject definite chronological conflicts; hide restricted aliases; prevent stale overwrites; preserve history on archive. Member merge exists as an additional workflow but is not required to describe basic CRUD here.

<!-- pagebreak -->
### 3.4 Relationship

#### 3.4.1 Create and edit relationships (UC-06)

**Trigger and actor.** The owner selects two eligible profiles in the same tree and supplies relationship type, source and effective-date information. Both profiles must exist and be available for mutation.

**FR-RL-01 – Parent–child relationships.** Canonical PARENT_CHILD points from parent to child, with BIOLOGICAL, ADOPTIVE or LEGAL parentage and a supported parent role. Do not store inferred sibling/grandparent edges as substitutes for known parent structure. A sourced assertion may record an ancestral or sibling claim when an intermediate path is unknown; it must not manufacture people or parent links.

**FR-RL-02 – Partnerships and multiple marriages.** SPOUSE/PARTNER uses a canonical member pair and an episode identifier. A–B and B–A must not create two accepted records for the same episode. Preserve remarriages, different partners and sourced episodes. A new spouse does not automatically become a child's biological parent.

**FR-RL-03 – Evidence status.** PROPOSED, ACCEPTED, DISPUTED and REJECTED describe acceptance of facts. Inference uses only eligible accepted data. Direct owner creation defaults to ACCEPTED when status is omitted; attaching evidence or submitting a proposal does not itself accept a relationship. Rejected facts retain status/history. The existing contract has no relationship DELETE endpoint.

**FR-RL-04 – Time.** Preserve effective start/end dates with their precision. Warn the owner when partnership periods may overlap, without treating the warning as a legal ruling. createdAt is not a marriage/adoption date. Biological relationships are not removed when a person dies or parents divorce.

#### 3.4.2 Validation and cycle handling

**FR-RL-05 – Structural invariants.** Reject self-edges, cross-tree endpoints, duplicate accepted facts and accepted ancestry cycles. A biological parent must not be demonstrably born on or after the child's birth. Do not apply biological-age checks to adoptive parentage or automatically reject a father who died before the child's birth. Each child has at most one accepted BIOLOGICAL FATHER and one accepted BIOLOGICAL MOTHER; there is no blanket two-parent cap across ADOPTIVE, LEGAL and UNSPECIFIED roles.

**FR-RL-06 – Cycle detection.** Build the accepted ancestry graph including PARENT_CHILD and ANCESTOR_ASSERTION. For an update, replace the old fact with the candidate and validate the resulting graph. Use Kahn topological processing: calculate indegrees, remove zero-indegree vertices and compare the processed count with the vertex count. Fewer processed vertices indicate a cycle. One validation pass over loaded vertices/edges is O(V + E). SPOUSE/PARTNER edges are excluded from the ancestry DAG.

**FR-RL-07 – Concurrency.** Acquire a database write lock on the tree before reading and validating mutation state, and hold it until transaction completion. For concurrent A→B and B→A requests, at most one opposite parent edge may commit as ACCEPTED; the final graph must remain acyclic. expectedVersion prevents stale-screen writes. A JVM-local lock is not a substitute for a database lock.

**FR-RL-08 – Validation boundaries.** Payload shape, enums, allowed fields and date formats belong in input validators. Whole-tree cycles, cardinality, versions and race-sensitive invariants remain inside the service transaction and tree lock. Proposal approval must reuse these checks rather than trusting an earlier submission-time validation.

**Exceptions and acceptance.** Missing/inaccessible endpoints return 404; malformed input returns 400; duplicate, version and ancestry conflicts return 409 according to the error contract. Test A→B→C followed by C→A, A→A, cross-tree endpoints, reversed partnership endpoints and valid distinct episodes. DISPUTED facts may retain conflicting claims for review without influencing accepted inference.

<!-- pagebreak -->
### 3.5 Kinship Resolver

#### 3.5.1 Find relationships (UC-07, UC-08)

**Trigger and actor.** An authorized reader selects A and B, BLOOD or FAMILY mode, and optionally an asOf date. Both people must be accessible in the same tree.

**FR-KS-01 – Permission-filtered snapshot.** Read a consistent snapshot of authorized nodes, edges and order evidence. Apply access control before traversal. Do not infer a relationship through hidden data and merely redact its display name. Return graphVersion, limits and completeness information.

**FR-KS-02 – Classification.** BLOOD uses biological parentage and eligible assertions. FAMILY also considers adoptive/legal parentage, partnership episodes, guardianship, foster care and supported affinity paths. Results may include identity, direct ancestry, shared parentage, siblings, parent siblings, cousins and affinity. Preserve independent relationship bases.

**FR-KS-03 – Proof-based calculation.** Enumerate bounded ancestral paths in the DAG, join paths through common ancestors, classify structures and group equivalent proofs. Do not assume a single shortest path represents all relationships. Equivalent proofs through a shared grandparent couple can be grouped; independent relationships are returned in relations[] with their proofs. Assertions must not generate fictitious parents or lowest common ancestors.

**FR-KS-04 – Uncertainty and limits.** Return RESOLVED, AMBIGUOUS, UNDETERMINED or SEARCH_LIMIT_REACHED. Absence of a path in accessible data means undetermined, not proof that people are unrelated. Exceeding the budget must be visible. Conflicting sources, dates or relative-order evidence must not be resolved by arbitrary selection.

#### 3.5.2 Resolve forms of address

**FR-KS-05 – Reciprocal output.** fromCallsTo means A addressing B; toCallsFrom is the reverse. Keep structural descriptions separately in fromToDescription/toFromDescription. The Vietnamese form “con” used by an aunt or uncle does not change the relationship into parent–child. Proof paths expose only accessible IDs and minimal explanatory information.

**FR-KS-06 – Sourced relative order.** For parent-sibling terms, compare that person with the parent in the relationship path, not with the child's age. For cousins, PARENT_ORDER uses the relevant parental branch order, while AGE_ORDER uses sufficiently certain birth-date intervals. DESCRIPTIVE returns neutral descriptions. Twins, incomplete dates and overlapping date intervals do not justify guessing seniority.

**FR-KS-07 – Vocabulary selection.** Apply the family's preset and term overrides. Request-level vocabulary/junior-address parameters affect that request only; omitted values inherit tree settings without a write or graphVersion increment. A regional preset is not a universal rule for every family in that region. Missing evidence, unspecified gender, conflicting order or truncated proofs must favor neutral descriptions.

**FR-KS-08 – Temporal evaluation and budgets.** Distinguish DEFINITELY_ACTIVE, POSSIBLY_ACTIVE, INACTIVE, HISTORICAL and NOT_APPLICABLE using effective-date intervals. maxDepth defaults to 20 and ranges from 1 to 40; maxPaths defaults to 5 and ranges from 1 to 20. includeArchived defaults to false and is owner-only when enabled. Source budgets are 10,000 nodes, 40,000 edges and 10,000 order assertions; exhaustion must not be reported as complete analysis.

**Acceptance examples.** A shared father with one unknown mother does not establish half-sibling status. An uncle younger than his nephew remains in the parental generation. Divorce does not remove blood relationships. A person who is both an adopted child and a biological grandchild retains both bases. Reversing A/B reverses address direction correctly.

<!-- pagebreak -->
### 3.6 Change Request

#### 3.6.1 Submit and track a proposal (UC-09, UC-10)

**Trigger and actors.** An ACTIVE Clan Administrator, Clan Manager or Clan Member, or the Clan Owner, proposes an edit to an accessible profile/relationship. The submitter tracks their proposal; the owner reviews proposals within the tree.

**FR-CR-01 – Submission.** Accept a required title of at most 255 characters, description of at most 4,000 characters, action and an object payload of at most 32,768 serialized characters. Supported actions are PATCH_MEMBER, CREATE_RELATIONSHIP and PATCH_RELATIONSHIP. PATCH requires targetId and the target's expectedVersion in the payload; CREATE_RELATIONSHIP rejects targetId. Use the direct-edit allowlist; a submitter cannot set relationship status to accept their own fact.

**FR-CR-02 – No mutation on submission.** Save PENDING without changing profiles, edges or inference results. Derive the proposer from authenticated identity, not a client-supplied proposerId. Legacy JSON without a valid action must not be executed as an instruction.

**FR-CR-03 – Scoped tracking.** Lists return summaries without full payloads. Details are available only to the owner or submitter, subject to current target access. List/count must use the same scope. Required extension: include review decisions and comments in authorized proposal details so the submitter can act on feedback. The current response does not yet expose those reviews.

#### 3.6.2 Review and apply a proposal (UC-11)

**FR-CR-04 – Decisions.** Only the owner submits a review with proposal expectedVersion ≥0, decision and a required comment of at most 2,000 characters. APPROVED applies the edit; REJECTED does not. REQUEST_CHANGES moves the proposal to DRAFT, after which a revised submission is created as a new proposal. The existing contract does not edit/resubmit the draft in place.

**FR-CR-05 – Atomic approval.** Authorize → lock the tree and read current proposal → verify PENDING and version → revalidate target, payload, target version and invariants → apply through shared mutation services → save review/status/audit → commit. A stale target, cycle or validation error rolls back the mutation, review and status transition together.

**FR-CR-06 – Single application.** Concurrent approvals of one proposal must not apply it twice. Combine the tree lock, status/version checks and final-review constraint. Retrying an already successful approval returns an appropriate conflict without a second mutation.

![Proposal review state flow](assets/proposal.png)

**Exceptions.** Missing/out-of-scope proposal: 404. Non-owner review: 403. Stale or already processed proposal: 409. Invalid payload: 400. CANCELLED can be produced by member-merge lifecycle handling; its existence does not imply a user-facing cancellation endpoint.

**Acceptance.** Submission leaves genealogy unchanged; rejection performs no mutation; approval applies once and records audit. Stale/cyclic approval leaves no successful review. Non-owner administrators/managers cannot approve. The baseline does not prohibit the owner from approving their own proposal.

<!-- pagebreak -->
### 3.7 Life Events

#### 3.7.1 Manage and view life events (UC-12, UC-13)

**Trigger and actors.** The owner opens a member's Events tab to add, edit or remove a milestone. Authorized readers open the timeline. The following requirements extend the existing Event model; the CRUD/timeline APIs are not implemented yet.

**FR-LE-01 – Milestones.** Each life event identifies one FamilyMember in the request's tree and clan. Data includes a name of 1–255 characters, event type, description of at most 5,000 characters, precision-aware dates, optional location and visibility. The timeline supports BIRTH, DEATH, MARRIAGE, DIVORCE, EDUCATION, CAREER, MIGRATION and OTHER. Manual event APIs accept only EDUCATION/CAREER/MIGRATION/OTHER; other milestones are derived from profiles/relationships.

**FR-LE-02 – Authoritative sources.** Birth/death and marriage milestones use profile/relationship facts as their source of truth. Do not permit a conflicting manual duplicate as a second primary source. Changes to those facts go through their corresponding profile/relationship APIs. Distinguish derived milestones from manually entered events.

**FR-LE-03 – Dates and order.** Use GenealogyDate for year-only, month-only, uncertain or lunar dates and startTime/endTime for precise timestamps. If both representations are supplied, they must agree. Do not fabricate midnight for an unknown time. Reject an end demonstrably before the start; preserve uncertainty otherwise. Display undated events separately. Stable ID ordering within an overlapping interval must not imply a known real-world sequence.

**FR-LE-04 – Access control.** Only the owner writes. Read access is the intersection of tree, member and event visibility. An event must not reveal a restricted person. An optional Location must belong to the same clan and be permitted for use. Non-owner administrators and managers do not receive event-write permission automatically.

**FR-LE-05 – Mutation and removal.** PATCH/DELETE requires expectedVersion, authorization and a tree lock before checks and writes. Record audit in the same transaction. If an Event has notification rules, donations, media or other blocking references, do not cascade-delete them; return 409 for dependency-aware handling. Successful deletion returns 204 while audit metadata remains.

**FR-LE-06 – Timeline.** Provide paginated accessible milestones with source markers PROFILE, RELATIONSHIP or EVENT. Do not send notifications, convert lunar dates or schedule anniversaries implicitly. Change proposals for event edits are outside the three currently supported proposal actions.

**Acceptance.** Test manual CRUD, cross-tree/cross-clan denial, restricted data, stale updates, year-only precision, derived birth milestones and deletion blocked by donation references. Add DTOs, services, controllers, appropriate schema changes and tests before declaring the feature complete.

<!-- pagebreak -->
### 3.8 Audit History

#### 3.8.1 Record and inspect history (UC-14)

**Trigger and actor.** The system records valid committed operations automatically. The owner opens the tree's History view. Non-owner clan roles cannot access the genealogy history API.

**FR-AH-01 – Recorded data.** Each entry identifies tree, authenticated actor, actionType, entityType, entityId, createdAt and prior/new version metadata. Profile, relationship and approval operations must be traceable. Clients cannot create, modify or delete history entries through a public API.

**FR-AH-02 – Transaction consistency.** Audit commits with the business mutation. Validation failure or rollback must not leave a successful-change history entry. Successful approval records separate proposal-review and entity-mutation audit entries. A correlationId that automatically links these records is not currently available.

**FR-AH-03 – Personal-data minimization.** oldValue/newValue store version metadata, not full copies of names, birth/death dates, biographies, source documents, signed URLs or tokens. Existing history supports operation tracing, not a complete content diff or automatic version restoration.

**FR-AH-04 – Retrieval.** Return tree-scoped paginated records in newest-first order with a maximum page size of 100. Verify ownership before querying or counting. Expose actorId/action/entity/version metadata without granting access to another user's account profile merely because their ID appears in audit.

**FR-AH-05 – Coverage for new features.** Add corresponding audit records when tree information, tree visibility and Life Events are implemented. A tree containing audit is referenced and cannot be hard-deleted. Retention, backups and data-removal procedures require an operational policy.

**Acceptance.** Actor/version are correct; client-supplied actor data cannot impersonate another user; rollback does not leave successful audit; all non-owner roles are denied history; oldValue/newValue contain no copied profile PII. The implementation must not claim DBA-resistant tamper protection without a separate mechanism.

<!-- pagebreak -->
## 4. Non-Functional Requirements

### 4.1 External Interfaces

| Interface | Requirement |
|---|---|
| Frontend ↔ BE 1 | REST JSON UTF-8 under /api/v1; JWT Bearer on protected endpoints; existing ApiResponse/PageResponse conventions. |
| Accounts and clans | Authenticated principal, persisted owner_id and membership status are authoritative. Roles are clan-scoped; a role label alone does not grant ownership. |
| Database | PostgreSQL for deployment and integration acceptance; Flyway-managed schema and Hibernate validate in the postgres profile. |
| Evidence storage | Source metadata and downloads follow ACL; private URLs are excluded from unauthorized output, audit and logs. |
| API documentation | Controllers, DTOs and OpenAPI must agree on parameters, enums, errors and examples. |

Exact dates use YYYY-MM-DD. Timestamps must have a documented timezone convention. Partial genealogy dates use structured calendar/precision/components. The default asOf date follows Vietnam business time. HTTP 204 has no response body. Do not assume the existing wrapper's body.status always equals the transport status without verifying or standardizing that contract.

### 4.2 Quality Attributes

The performance and operational thresholds below are proposed acceptance targets to measure in an agreed environment, not newly measured results.

| ID | Attribute | Acceptance criterion and verification |
|---|---|---|
| NFR-01 | Security | Every read/count/path enforces scope. Cross-tree, hidden-node, forged-role, non-owner role and no-JWT tests pass. Use HTTPS at deployment ingress and exclude tokens/PII from logs. |
| NFR-02 | Integrity | Zero accepted cycles, double applications or stale overwrites in PostgreSQL concurrency cases; verify final database state. |
| NFR-03 | Read consistency | Graph/kinship uses a consistent snapshot, without mixing versions of nodes and edges; truncation is explicitly reported. |
| NFR-04 | Read performance | Target p95 ≤500 ms for read/search and ≤1,500 ms for kinship on a 10,000-profile tree; measure 20 concurrent users for 10 minutes after warm-up. |
| NFR-05 | Measurement conditions | Record CPU/RAM/JDK/DB, dataset, edge counts and pool settings; proposed baseline 4 vCPU/8 GB RAM. Report errors, throughput, p95 and budget-exhaustion rate separately. |
| NFR-06 | Recoverability | Database/validation errors do not partially commit. Daily backups and restore rehearsal target RPO ≤24 hours and RTO ≤4 hours. |
| NFR-07 | Availability | Target 99.5% monthly availability outside announced maintenance, measured by monitoring rather than inferred from unit tests. |
| NFR-08 | Usability | Errors identify actionable fields/categories, preserve entered data and clearly distinguish uncertain results. Vietnamese names display correctly. |
| NFR-09 | Maintainability | Use domain modules; separate input validators from locked invariants; share direct-edit and approval business rules. |
| NFR-10 | Verification | Unit, HTTP integration and PostgreSQL constraint/concurrency checks pass. Cover valid, invalid and unauthorized cases for each business change. |

Benchmarks that return SEARCH_LIMIT_REACHED must disclose that rate and must not claim complete analysis of the entire dataset. H2 provides fast feedback but does not replace PostgreSQL locking and constraint verification.

<!-- pagebreak -->
## 5. Requirement Appendix

### 5.1 Business Rules

| ID | Rule definition |
|---|---|
| BR-01 | A tree belongs to one clan. Direct genealogy management is authorized by persisted clan.owner_id. |
| BR-02 | The supported role codes are CLAN_ADMINISTRATOR, CLAN_MANAGER and CLAN_MEMBER. Role assignment alone does not transfer ownership or grant direct genealogy writes. |
| BR-03 | All protected genealogy endpoints require JWT. Non-owner reads require ACTIVE membership; null-owner clans fail closed. |
| BR-04 | User and FamilyMember are separate concepts; profile CRUD cannot create account consent or assign userId. |
| BR-05 | Relationship endpoints belong to the same tree and cannot be the same person. |
| BR-06 | Accepted ancestry is acyclic. SPOUSE/PARTNER does not participate in the ancestry DAG. |
| BR-07 | Biological parent cardinality is role-specific; adoptive/legal/unspecified parentage is not subject to a blanket two-parent cap. |
| BR-08 | Unknown parentage does not prove half-sibling status. Partnership does not imply parentage. |
| BR-09 | Partnerships use a canonical pair and episode; remarriage preserves prior episodes. |
| BR-10 | PROPOSED/DISPUTED/REJECTED facts do not automatically become accepted inference evidence. |
| BR-11 | Partial dates preserve precision; do not invent missing components, convert lunar dates or use createdAt as an effective date. |
| BR-12 | Reject demonstrably invalid chronology. Parent-age reference warnings are not legal conclusions or universal historical restrictions. |
| BR-13 | Apply visibility before search/count/traversal; hidden data cannot bridge an inferred path. |
| BR-14 | Structural mutations retain the tree lock across validation and write; expectedVersion prevents stale edits. |
| BR-15 | A proposal affects genealogy only after approval; review and application share a transaction. |
| BR-16 | REQUEST_CHANGES produces DRAFT; a corrected submission is a new proposal under the current contract. |
| BR-17 | Forms of address follow structure and evidence; missing order uses a neutral description. |
| BR-18 | No discovered path does not prove unrelatedness. Exhausted budgets must be reported. |
| BR-19 | Archive retains references. Profile deletion is blocked by business dependencies; trees with profiles, proposals or audit cannot be hard-deleted. |
| BR-20 | Audit derives the actor server-side and stores necessary metadata without full PII snapshots. |
| BR-21 | Tree, member and event permissions intersect; a timeline entry cannot silently create parentage or marriage facts. |

### 5.2 Common Requirements

**CR-01 – Scope.** Validate IDs from paths, queries and bodies against permissions, not existence alone. Missing/inaccessible objects use a non-disclosing response; unauthorized writes to a known scope use 403 as defined by the contract.

**CR-02 – Input and errors.** Use PATCH allowlists, explicit omission/null semantics and expectedVersion where required. Reject invalid JSON types rather than silently coercing them. Errors must not expose raw SQL, stack traces or another person's private data.

**CR-03 – Pagination.** Use page ≥0 and size 1–100 unless an endpoint defines a narrower limit. Use stable ordering. Empty collections return 200, not object-not-found 404. Counts use the same visibility predicates as results.

**CR-04 – Module boundaries.** Keep genealogy business logic in module/familytree and event logic in module/event; common contains shared infrastructure. Do not recreate global controller/service/repository/entity packages. Transactions, constraints and error mappings remain consistent with the API contract.

### 5.3 Application Messages List

MSG identifiers are SRS references for interface messages, not a claim that the backend already returns these identifiers. The frontend maps actual HTTP/errorCode values to appropriate text without leaking inaccessible information.

| Code | Context | Proposed message |
|---|---|---|
| MSG-01 | Successful create/update | Genealogy information has been saved. |
| MSG-02 | Empty result | No matching results are available within your access scope. |
| MSG-03 | Invalid input | Please check the highlighted fields. |
| MSG-04 | Missing/expired session | Please sign in to continue. |
| MSG-05 | Unauthorized operation | You do not have permission to perform this action. |
| MSG-06 | Missing/inaccessible object | The requested information could not be found. |
| MSG-07 | Version conflict | This record has changed. Reload and review it before saving. |
| MSG-08 | Ancestry cycle | This relationship would create an ancestry cycle. Please review it. |
| MSG-09 | Dependency prevents deletion | This record cannot be deleted because it is still in use. |
| MSG-10 | Proposal submitted | Your proposal has been submitted for review. |
| MSG-11 | Approval applied | The proposal has been approved and the change applied. |
| MSG-12 | UNDETERMINED | There is insufficient accessible information to determine this relationship. |
| MSG-13 | AMBIGUOUS | Several possibilities or conflicting facts remain. |
| MSG-14 | SEARCH_LIMIT_REACHED | The search limit was reached. Results may be incomplete. |
| MSG-15 | Service unavailable | This feature is temporarily unavailable. Please try again later. |

<!-- pagebreak -->
### 5.4 API Catalogue

The common prefix is /api/v1. {treeId}, {memberId} and {id} denote path parameters. Existing and proposed interfaces are separated. Successful GET requests return HTTP 200; collection pagination follows each endpoint's contract.

#### 5.4.1 Existing APIs

| Group | Method and route | Function |
|---|---|---|
| Family Tree | POST /family-trees | Create a tree; 201. |
| Family Tree | GET /family-trees?clanId=…; GET /family-trees/{id} | List/tree details. |
| Family Tree | PATCH /family-trees/{id}/settings | Update version-checked settings; 200. |
| Family Tree | DELETE /family-trees/{id} | Eligible tree deletion; 204 or 409. |
| Member | POST /family-members | Create a profile in familyTreeId; 201. |
| Member | GET /family-members?familyTreeId=…; GET /family-members/{id} | List/profile details. |
| Member | PATCH /family-members/{id} | Version-checked profile update; 200. |
| Member | DELETE /family-members/{id} | Eligible profile deletion; 204 or 409. |
| Member | GET /family-trees/{treeId}/members/search; GET …/members/suggestions | Tree-scoped search/suggestions. |
| Lifecycle | POST /family-trees/{treeId}/members/{id}/archive; POST …/{id}/restore | Version-checked archive/restore; 200. |
| Relationship | POST /family-trees/{treeId}/relationships | Create a relationship; 201. |
| Relationship | GET /family-trees/{treeId}/relationships; GET …/relationships/{id} | List/relationship details. |
| Relationship | PATCH /family-trees/{treeId}/relationships/{id} | Update facts/status; 200. |
| Graph | GET /family-trees/{treeId}/graph | Authorized graph snapshot. |
| Kinship | GET /family-trees/{treeId}/kinship | Relationships, reciprocal address and proofs. |
| Change Request | POST /family-trees/{treeId}/proposals | Submit a proposal; 201. |
| Change Request | GET /family-trees/{treeId}/proposals; GET …/proposals/{id} | Scoped list/details. |
| Change Request | POST /family-trees/{treeId}/proposals/{id}/review | Approve/reject/request changes; 200. |
| Audit History | GET /family-trees/{treeId}/history | Owner-only metadata history. |

An abbreviated “…/” route inherits the corresponding prefix in the same row. Existing sibling-order, account-link, evidence, privacy and merge interfaces support the module but do not enlarge the seven main feature groups in this specification.

#### 5.4.2 Required API additions

| Requirement | Proposed contract | Data and policy |
|---|---|---|
| FR-FT-03, 04 | PATCH /family-trees/{id} | expectedVersion and name/description/avatarUrl/visibility; owner-only; 200. |
| FR-CR-03 | Extend GET /family-trees/{treeId}/proposals/{id} | Add reviews[] with reviewerId, decision, comment and createdAt; retain detail ACL. |
| FR-LE-01, 04, 05 | POST /family-trees/{treeId}/members/{memberId}/life-events | Manual event, validated member/clan scope; 201. |
| FR-LE-06 | GET /family-trees/{treeId}/members/{memberId}/timeline | Combine authorized PROFILE/RELATIONSHIP/EVENT milestones; 200. |
| FR-LE-01, 04 | GET /family-trees/{treeId}/members/{memberId}/life-events/{eventId} | Manual event details; 200. |
| FR-LE-03, 05 | PATCH /family-trees/{treeId}/members/{memberId}/life-events/{eventId} | expectedVersion, date/scope checks; 200. |
| FR-LE-05 | DELETE /family-trees/{treeId}/members/{memberId}/life-events/{eventId}?expectedVersion=… | Eligible deletion; 204; dependencies/stale version: 409. |

These routes are proposed contracts for implementation, not currently callable APIs. Life-event business services remain in module/event, with clear service-level access to genealogy authorization.

#### 5.4.3 Request examples

**Kinship query.** GET /api/v1/family-trees/10/kinship?fromMemberId=101&toMemberId=102&mode=FAMILY&asOf=2026-10-17&maxDepth=20&maxPaths=5. IDs are illustrative; the caller must have access to the tree and both profiles.

**Profile PATCH.** Body: {"expectedVersion":3,"fullName":"Nguyen Van An"}. If the current version differs from 3, return conflict rather than retrying an overwrite automatically.

**Proposal review.** Body: {"expectedVersion":1,"decision":"APPROVED","comment":"Verified against the family record."}. This expectedVersion belongs to the proposal; a PATCH payload within it also carries the target entity's version.

<!-- pagebreak -->
### 5.5 Unit and Integration Tests

Unit tests verify algorithms, dates and relative order independently of infrastructure. Integration tests exercise HTTP through real JWT/filter, service and database layers; external services may be mocked where appropriate. Run constraint and race tests on a dedicated PostgreSQL test database, never on real family data.

The cases below are an acceptance plan. A Unit/Integration label describes the test level; it does not assert that a corresponding automated test already exists or has been executed. New functionality requires new tests, including review-feedback retrieval and the complete REQUEST_CHANGES flow.

| ID | Requirement / UC | Level | Scenario and expected result |
|---|---|---|---|
| TC-01 | FR-FT-01 / UC-01 | Integration | Owner creates a tree in the correct clan: 201. Non-owner creation is denied. |
| TC-02 | FR-FT-02 / UC-02 | Integration | No-JWT access is denied; outsiders cannot read or count other-clan genealogy. |
| TC-03 | FR-FT-03 / UC-02 | New integration | Stale tree PATCH returns 409 without overwriting name/version. |
| TC-04 | FR-FT-04 / UC-02 | New integration | RESTRICTED tree blocks non-owner detail/search/graph/kinship/proposal access. |
| TC-05 | FR-FT-06 / UC-03 | Integration | Empty tree deletion returns 204; a tree with audit returns 409. |
| TC-06 | FR-MB-01, 02 / UC-04 | Unit + integration | One-character/Unicode names, year-only dates and UNKNOWN status are preserved. |
| TC-07 | FR-MB-02, 03 / UC-04 | Unit + integration | Definite death-before-birth is rejected; lunar/partial dates are not fabricated as Gregorian dates. |
| TC-08 | FR-MB-03 / UC-04 | Integration | One invalid field rejects the entire PATCH without partial changes or successful audit. |
| TC-09 | FR-MB-04, 05 / UC-05 | Integration | Restricted profiles/aliases do not leak through search, suggestions or counts. |
| TC-10 | FR-MB-05 / UC-05 | Unit + integration | Accent/đ matching, deduplication and ranking before pagination are correct. |
| TC-11 | FR-MB-07 / UC-04 | Integration | Archive hides by default; restore checks version; dependency-blocked delete returns 409. |
| TC-12 | FR-RL-01, 05 / UC-06 | Unit + integration | Reject self/cross-tree edges; preserve canonical parent direction. |
| TC-13 | FR-RL-05, 06 / UC-06 | Unit + integration | A→B→C then C→A is rejected; partnership is not an ancestry cycle. |
| TC-14 | FR-RL-07 / UC-06 | PostgreSQL race | Concurrent opposite parent edges produce at most one accepted edge; final graph is acyclic. |
| TC-15 | FR-RL-02 / UC-06 | Integration + SQL | Reversed endpoints cannot duplicate an episode; valid distinct episodes remain. |
| TC-16 | FR-RL-05 / UC-06 | Unit + integration | Reject definite biological parent/child age conflict; do not apply it to adoptive parentage. |
| TC-17 | FR-KS-01 / UC-07, 08 | Integration | A path through a hidden node/edge is unavailable to that caller. |
| TC-18 | FR-KS-02, 03 / UC-08 | Unit | Handle partial shared-parent data, equivalent proofs and independent ancestral paths correctly. |
| TC-19 | FR-KS-04, 08 / UC-08 | Unit + integration | No path returns UNDETERMINED; exhausted budget returns SEARCH_LIMIT_REACHED. |
| TC-20 | FR-KS-05, 06 / UC-08 | Unit | A younger uncle retains the correct generation; reversing A/B reverses address direction. |
| TC-21 | FR-KS-06, 07 / UC-08 | Unit + integration | Missing/conflicting order keeps descriptions; request vocabulary does not mutate settings/version. |
| TC-22 | FR-KS-02, 08 / UC-08 | Unit + integration | Preserve adoptive and blood bases; asOf evaluates individual episodes. |
| TC-23 | FR-CR-01, 02 / UC-09 | Integration | PENDING submission changes no genealogy; unknown fields/self-assigned acceptance are rejected. |
| TC-24 | FR-CR-03 / UC-10 | Integration + additions | Scope proposal payload/count/feedback to owner or permitted submitter. |
| TC-25 | FR-CR-04, 05 / UC-11 | Integration | Approval applies; rejection does not; request-changes produces DRAFT. |
| TC-26 | FR-CR-05, 06 / UC-11 | Integration + race | Stale/cyclic approval rolls back review; double approval applies once. |
| TC-27 | FR-LE-01, 03 / UC-12 | New unit + integration | Manual-event CRUD preserves partial dates; invalid chronology is rejected. |
| TC-28 | FR-LE-04, 05 / UC-12 | New integration | Deny cross-tree/private/stale operations; do not cascade-delete donation-linked events. |
| TC-29 | FR-LE-02, 06 / UC-13 | New integration | Timeline derives birth/death from profiles and hides restricted milestones. |
| TC-30 | FR-AH-01, 02 / UC-14 | Integration | Correct actor/version; rollback leaves no successful-change audit entry. |
| TC-31 | FR-AH-03, 04 / UC-14 | Integration | History is owner-only; no copied name/date/signed-URL/token payloads. |
| TC-32 | NFR-04, 05 | New performance | Measure p95, throughput, errors and budget exhaustion under documented conditions. |
| TC-33 | BR-01…03 / all | Role integration | Non-owner CLAN_ADMINISTRATOR and CLAN_MANAGER have no direct write, review or history access; ACTIVE scoped reads/proposals work. |
| TC-34 | BR-02, 03 / all | Role integration | Role assignment does not change ownership; PENDING/INACTIVE/REMOVED/BANNED non-owners fail reads; null-owner clans fail closed. |

**Build acceptance.** Run mvn clean install after each implemented change and report actual tests, failures, errors, skips and environment. Verify PostgreSQL with Flyway, Hibernate validate, direct SQL constraints and critical races. A planned test can be marked passed only after implementation and a recorded execution.

**Historical evidence.** memory.md records a 14 October 2026 full-suite result of 770/770 passing on H2 and on PostgreSQL 17.10, with 74 suites and no failures/errors/skips. This is a historical whole-backend result, not 770 BE 1-only tests, not a run performed for this report, and not evidence for unimplemented Life Events or newly revised role cases.

### 5.6 Traceability and deliverables

| Requirement group | Use cases | Main rules | Acceptance tests |
|---|---|---|---|
| FR-FT-01…06 | UC-01…03 | BR-01…03, 14, 19 | TC-01…05, 33, 34 |
| FR-MB-01…07 | UC-04, 05 | BR-04, 11, 13, 14, 19 | TC-06…11, 33, 34 |
| FR-RL-01…08 | UC-06 | BR-05…12, 14 | TC-12…16, 33 |
| FR-KS-01…08 | UC-07, 08 | BR-08, 11, 13, 17, 18 | TC-17…22, 34 |
| FR-CR-01…06 | UC-09…11 | BR-01…03, 10, 14…16 | TC-23…26, 33, 34 |
| FR-LE-01…06 | UC-12, 13 | BR-11, 13, 14, 19, 21 | TC-27…29, 33, 34 |
| FR-AH-01…05 | UC-14 | BR-01, 14, 15, 19, 20 | TC-30, 31, 33 |
| NFR-01…10 | Cross-cutting | Authorization/integrity/operations | Security/DB regression; TC-32…34 |

BE 1 deliverables include the specification and ERD, API/DTO/error contracts, domain-scoped code, validation/cycle/concurrency behavior, unit/integration tests, dated build evidence and known limitations. The diagrams in this report support the specification; the project's master ERD remains a separately maintained artifact.

<!-- pagebreak -->
### 5.7 Implementation status and remaining work

| Group | Source-reviewed status on 17 Oct 2026 | Remaining work within this SRS |
|---|---|---|
| Roles and authorization | Current enum has CLAN_ADMINISTRATOR, CLAN_MANAGER and CLAN_MEMBER. Genealogy writes use owner_id; non-owner reads use ACTIVE membership. | Verify role regression cases. Delegated manager writes are not implemented or assumed by this baseline. |
| Family Tree | Create/read/dependency-aware delete and settings PATCH exist. | General-information PATCH; tree visibility storage and enforcement. |
| Member | CRUD, precision-aware dates, aliases, search, archive/restore and authorization exist. | Frontend integration and acceptance against family data policies. |
| Relationship | POST/GET/PATCH, status/episode, validation and locked cycle detection exist. | Family-case acceptance; relationship DELETE is not part of the baseline. |
| Kinship Resolver | BLOOD/FAMILY, proofs, temporal evaluation, reciprocal address and vocabulary settings exist. | Cultural/family acceptance; no claim of universal customary coverage. |
| Change Request | Three actions, submission/list/details/review, atomic application and double-approval protection exist. | Expose review feedback in authorized details; review UI; revised submissions use new proposals. |
| Life Events | Event entity/repository exist; profile stores birth/death/anniversary information. | CRUD/timeline APIs, DTOs/services, data extensions, scope/version/audit and tests. |
| Audit History | Metadata audit and owner-only GET history exist. | Add coverage for new tree-edit/visibility and Life Event operations. |
| Non-functional | Historical regression and benchmark reports exist. | Measure agreed acceptance targets; verify deployment backup/restore and availability. |

Recommended completion order: confirm tree visibility and Life Event contracts; implement each slice with appropriate schema changes; add audit and tests; integrate frontend; conduct performance and family-data acceptance. Do not modify or delete an applied migration to complete missing features.

### 5.8 Project references

| Ref. | Project source | Use in this specification |
|---|---|---|
| REF-01 | Supplied Report 3 – Software Requirement Specification template | Overall structure, actors/use cases, functional requirements, quality attributes and appendices. |
| REF-02 | memory.md; AGENTS.md | Architecture, decisions, limitations and dated historical test results. |
| REF-03 | module/clan/enums/ClanRoleType.java; ClanServiceImpl.java; ClanAuthorization.java | Current role codes, role bootstrap and persisted ownership policy. |
| REF-04 | module/familytree/support/FamilyTreeAuthorization.java | Actual read/write authorization and member visibility. |
| REF-05 | docs/genealogy-search-api-contract.md | Graph, kinship, proposal and audit contracts, checked against current source. |
| REF-06 | docs/genealogy-search-test-report.md; benchmark report dated 2026-10-04 | Historical test methodology, performance evidence and limits. |
| REF-07 | src/main/java/com/company/project/module/familytree/ | Current controllers, DTOs, entities, services, validators and resolver. |
| REF-08 | src/main/java/com/company/project/module/event/ | Existing Event model/repository and missing Life Event business APIs. |
| REF-09 | src/main/resources/db/migration/V1__baseline.sql | Tables, references and constraints used for data-model review. |
| REF-10 | src/test/java/com/company/project/module/familytree/ | Existing unit/integration test sources and regression scenarios. |

Paths beginning with module/ are relative to src/main/java/com/company/project/. Where historical documents use different role terminology, the current ClanRoleType and authorization source take precedence for this report.
