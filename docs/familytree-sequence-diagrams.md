# VietLineage - Family Tree Sequence Diagrams

English edition, based on the backend source reviewed on **30 October 2026**.

## Open in draw.io

**[Download the editable 7-page draw.io file](diagrams/familytree-sequence/english/vietlineage-familytree-sequences-en.drawio)**

In draw.io, select **File > Open From > Device**, then select the file above. Use the page tabs to switch between flows. To add a diagram to an existing document, use **File > Import From > Device** and choose one of the single-page files below. See the official [open](https://www.drawio.com/docs/manual/open-diagram-file/) and [import](https://www.drawio.com/docs/manual/import/) instructions.

The draw.io files contain native editable shapes, text, connectors, activation bars and UML frames. They do not embed the entire diagram as an image. Message labels are attached to their connectors; you can edit labels, reposition elements and adjust connector points. Automatic sequence-layout regeneration is available separately through PlantUML.

## Diagram files

| Page | Flow | Editable draw.io | PNG | SVG |
|---|---|---|---|---|
| 0 | Family Tree Overview | [Open](diagrams/familytree-sequence/english/00-overview.drawio) | [Preview](diagrams/familytree-sequence/english/00-overview.png) | [Vector](diagrams/familytree-sequence/english/00-overview.svg) |
| 1 | Create Family Tree | [Open](diagrams/familytree-sequence/english/01-create-family-tree.drawio) | [Preview](diagrams/familytree-sequence/english/01-create-family-tree.png) | [Vector](diagrams/familytree-sequence/english/01-create-family-tree.svg) |
| 2 | View Family Tree Graph | [Open](diagrams/familytree-sequence/english/02-view-family-graph.drawio) | [Preview](diagrams/familytree-sequence/english/02-view-family-graph.png) | [Vector](diagrams/familytree-sequence/english/02-view-family-graph.svg) |
| 3 | Add Family Member | [Open](diagrams/familytree-sequence/english/03-add-family-member.drawio) | [Preview](diagrams/familytree-sequence/english/03-add-family-member.png) | [Vector](diagrams/familytree-sequence/english/03-add-family-member.svg) |
| 4 | Create Family Relationship | [Open](diagrams/familytree-sequence/english/04-create-relationship.drawio) | [Preview](diagrams/familytree-sequence/english/04-create-relationship.png) | [Vector](diagrams/familytree-sequence/english/04-create-relationship.svg) |
| 5 | Update Family Member | [Open](diagrams/familytree-sequence/english/05-update-family-member.drawio) | [Preview](diagrams/familytree-sequence/english/05-update-family-member.png) | [Vector](diagrams/familytree-sequence/english/05-update-family-member.svg) |
| 6 | Submit and Review Change Proposal | [Open](diagrams/familytree-sequence/english/06-submit-review-proposal.drawio) | [Preview](diagrams/familytree-sequence/english/06-submit-review-proposal.png) | [Vector](diagrams/familytree-sequence/english/06-submit-review-proposal.svg) |

[English PlantUML source](diagrams/familytree-sequence/english/familytree-sequences-en.puml) contains all seven diagrams. Each `@startuml ... @enduml` block can also be used independently. The PNG/SVG previews are rendered from that source; the draw.io files preserve its layout as native elements.

## Scope and notation

- `FamilyTreeUI` represents the expected frontend interaction. It does not assert that the frontend has already implemented these screens. Controller, service, method and API names follow the current backend.
- The overview groups controllers and services. Detailed diagrams identify the concrete classes. The repository lifeline groups repositories and, where labelled, `EntityManager`. Mapper, validator and `GenealogyAudit` calls are abbreviated at their call sites.
- SELECT/INSERT/UPDATE labels describe database operations; they are not captured runtime SQL. Hibernate may flush during a query or at commit.
- Requests require a valid JWT. Common security filters and exception handlers are omitted. Service exceptions are shown as the corresponding HTTP responses.
- An error terminates its request. Secondary errors shown in notes do not proceed through later success steps.
- `alt` selects an alternative; `opt` runs conditionally; `break` stops the remaining interaction when proposal application fails; `ref` reuses another detailed flow.

## Business rules

1. The clan owner is the user referenced by `clans.owner_id`. `CLAN_ADMINISTRATOR` and `CLAN_MANAGER` roles do not grant direct genealogy write access. The owner and members with `ACTIVE` membership may read when the clan has an owner.
2. Non-owners only see data within their visibility scope. Graph edges must be `ACCEPTED`. Only the owner may request `includeArchived=true`.
3. Creating trees and adding profiles enforce subscription quotas at clan scope. Adding a profile acquires the clan lock before the tree lock. Tree mutation and invariant checks run within the same write transaction.
4. Creating a profile does not automatically create relationships. Parent-child and partner links use the relationships API.
5. `expectedVersion` belongs to the object being changed. Profile updates use the member version; proposal reviews use the proposal version; a proposal PATCH payload carries a separate target version.
6. Supported proposal actions are `PATCH_MEMBER`, `CREATE_RELATIONSHIP` and `PATCH_RELATIONSHIP`. Submission only saves `PENDING`. Approval applies the payload and stores the review decision atomically. Application errors roll back the transaction.
7. `REJECTED` changes the proposal status. `REQUEST_CHANGES` changes it to `DRAFT`. There is currently no edit/resubmit endpoint for DRAFT proposals; corrected content requires a new proposal.
8. The proposal review service does not automatically send email or notifications. Audit records contain metadata and versions rather than full undo snapshots.

## Previews

### 0. Family Tree Overview

![Family Tree Overview](diagrams/familytree-sequence/english/00-overview.png)

### 1. Create Family Tree

![Create Family Tree](diagrams/familytree-sequence/english/01-create-family-tree.png)

### 2. View Family Tree Graph

![View Family Tree Graph](diagrams/familytree-sequence/english/02-view-family-graph.png)

### 3. Add Family Member

![Add Family Member](diagrams/familytree-sequence/english/03-add-family-member.png)

### 4. Create Family Relationship

![Create Family Relationship](diagrams/familytree-sequence/english/04-create-relationship.png)

### 5. Update Family Member

![Update Family Member](diagrams/familytree-sequence/english/05-update-family-member.png)

### 6. Submit and Review Change Proposal

![Submit and Review Change Proposal](diagrams/familytree-sequence/english/06-submit-review-proposal.png)


## Source references

| Area | Backend source |
|---|---|
| Tree endpoints | [FamilyTreeController](../src/main/java/com/company/project/module/familytree/controller/FamilyTreeController.java) |
| Create tree and enforce quotas | [FamilyTreeServiceImpl](../src/main/java/com/company/project/module/familytree/service/impl/FamilyTreeServiceImpl.java), [SubscriptionServiceImpl](../src/main/java/com/company/project/module/subscription/service/impl/SubscriptionServiceImpl.java) |
| Tree access and locking | [FamilyTreeAuthorization](../src/main/java/com/company/project/module/familytree/support/FamilyTreeAuthorization.java), [ClanAuthorization](../src/main/java/com/company/project/module/clan/service/ClanAuthorization.java), [FamilyTreeRepository](../src/main/java/com/company/project/module/familytree/repository/FamilyTreeRepository.java) |
| Clan lock and quota access | [SubscriptionAccess](../src/main/java/com/company/project/module/subscription/support/SubscriptionAccess.java) |
| Graph read and traversal | [FamilyGraphController](../src/main/java/com/company/project/module/familytree/controller/FamilyGraphController.java), [FamilyGraphServiceImpl](../src/main/java/com/company/project/module/familytree/service/impl/FamilyGraphServiceImpl.java) |
| Create/update profiles | [FamilyMemberController](../src/main/java/com/company/project/module/familytree/controller/FamilyMemberController.java), [FamilyMemberServiceImpl](../src/main/java/com/company/project/module/familytree/service/impl/FamilyMemberServiceImpl.java) |
| Relationships and invariants | [FamilyRelationshipServiceImpl](../src/main/java/com/company/project/module/familytree/service/impl/FamilyRelationshipServiceImpl.java), [FamilyRelationshipInvariantServiceImpl](../src/main/java/com/company/project/module/familytree/service/impl/FamilyRelationshipInvariantServiceImpl.java) |
| Submit and review proposals | [ChangeProposalController](../src/main/java/com/company/project/module/familytree/controller/ChangeProposalController.java), [ChangeProposalServiceImpl](../src/main/java/com/company/project/module/familytree/service/impl/ChangeProposalServiceImpl.java) |
| Audit | [GenealogyAudit](../src/main/java/com/company/project/module/familytree/support/GenealogyAudit.java) |

This set covers the seven flows listed above. Merge, evidence, privacy, account linking, kinship, archive/restore, tree deletion and settings are outside this set.

Only documentation and diagram artifacts were changed. These diagrams describe source behavior; they do not constitute backend runtime test results.
