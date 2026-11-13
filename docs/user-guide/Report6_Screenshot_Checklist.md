# VietLineage Report 6 screenshot checklist

Document language: English. Capture screenshots later and replace the corresponding numbered notes in the Word document.

Use the API-connected release, fictional data, one consistent desktop viewport, and screenshots taken after loading. Never include passwords, OTPs, live invitation codes, JWTs, signed URLs or payment details.

| ID | Screen | Route or location | Capture instruction |
| --- | --- | --- | --- |
| S01 | Local services ready | `Backend terminal` | Show the Compose service status and exit codes, without environment variables or passwords. |
| S02 | Application entry and signed-in workspace | `/login and /dashboard` | Capture the home or login page, followed by the owner workspace with the selected clan and tree visible. |
| S03 | Main navigation and selected workspace | `/dashboard` | Show the sidebar, selected clan and tree, and dashboard overview. |
| S04 | Registration form | `/register and /verify-email` | Show the field layout and validation guidance; mask the password. |
| S05 | Email verification | `/register and /verify-email` | Show the OTP form or success state without a usable code. |
| S06 | Sign-in result | `/login, /forgot-password and /reset-password` | Show the login form and destination after successful sign-in. |
| S07 | Password recovery | `/login, /forgot-password and /reset-password` | Show the reset form and completion message; omit the code and new password. |
| S08 | Clan onboarding | `/join` | Show existing memberships and invitation entry. |
| S09 | Clan creation or invitation confirmation | `/join` | Show the confirmation details and the resulting selected clan. |
| S10 | Tree list and create dialog | `/trees and /tree` | Show a tree card and the create form with fictional information. |
| S11 | Family tree workspace | `/trees and /tree` | Show a readable graph, selected person and navigation controls. |
| S12 | Person form | `/members, /members/new and /members/:memberId/edit` | Show name, life status and date precision controls using fictional data. |
| S13 | Saved person details | `/members, /members/new and /members/:memberId/edit` | Show the saved details or a clearly identified pending proposal. |
| S14 | Relationship entry | `/tree, /members/:memberId and /family-records` | Show the parentage or partnership fields and both selected people. |
| S15 | Relationship on the graph | `/tree, /members/:memberId and /family-records` | Show the resulting connectors and the person’s family information. |
| S16 | Kinship lookup | `/relationships and /settings/privacy` | Show two selected people and the relationship result with its path. |
| S17 | Vocabulary settings | `/relationships and /settings/privacy` | Show the regional vocabulary and junior-address controls. |
| S18 | TNL invitation preview | `/tree and /linked-trees/:linkId` | Show the source and destination details; conceal a still-usable invitation code. |
| S19 | Linked tree view | `/tree and /linked-trees/:linkId` | Show the destination tree name and read-only navigation state. |
| S20 | Evidence and extended record | `/family-records, /requests and /administration/approvals` | Show the person, source list and timeline. |
| S21 | Proposal review | `/family-records, /requests and /administration/approvals` | Show the old and proposed values and the review actions. |
| S22 | Membership and role management | `/administration/permissions` | Show the account list and the selected account’s role. |
| S23 | Account to person link | `/administration/permissions` | Show the selected genealogy profile and the saved association. |
| S24 | Event form | `/events, /events/new and /events/:eventId` | Show the title, time and location inputs. |
| S25 | Published event | `/events, /events/new and /events/:eventId` | Show the event detail and published status. |
| S26 | Notification inbox | `/notifications and /requests` | Show unread and read items with fictional content. |
| S27 | Request history | `/notifications and /requests` | Show a proposal or report with its current status and response. |
| S28 | Heritage library | `/heritage and /heritage/albums/:albumId` | Show album cards and the create-album entry. |
| S29 | Album content | `/heritage and /heritage/albums/:albumId` | Show the upload controls and a successfully stored fictional media item. |
| S30 | Restoration input and allowance | `/heritage/restore` | Show file requirements, mode selection and consent controls. |
| S31 | Restoration status or result | `/heritage/restore` | Show the actual returned status; insert a comparison only when a real completed result exists. |
| S32 | Website editor | `/administration/public-page and /website` | Show the introduction, audience selection and preview. |
| S33 | Published website | `/administration/public-page and /website` | Show the actual reader view and its intended access context. |
| S34 | Plans and usage | `/subscription` | Show the current plan, usage and available plan comparison. |
| S35 | Order status | `/subscription` | Show the server-confirmed order state; hide payment links and payment details. |
| S36 | Contribution campaign | `/donations` | Show purpose, campaign state and the contribution entry. |
| S37 | Contribution history | `/donations` | Show a fictional record and its explicit pending or confirmed state. |
| S38 | Account or privacy settings | `/account, /settings/privacy and /platform` | Show a non-sensitive account or policy form. |
| S39 | Platform administration | `/account, /settings/privacy and /platform` | Show an authorized management view with fictional account data. |
| S40 | Tree export | `/tree` | Show the export dialog and a readable exported diagram using fictional people. |

## Verification scope

The document was prepared by inspecting the supplied template, backend configuration, frontend API routes and relevant workflow source. Installation and application workflows were not executed during document authoring. The screenshot set is intentionally deferred at the user’s request.

Before final submission, insert the screenshots, confirm the actual deployment’s optional services, attach the selected source versions and team deliverables, then update the table of contents and regenerate the PDF.

Known distinction: TNL is directional read-only tree navigation. GLK is a separate cross-clan relationship mechanism; do not use a GLK code in the TNL form. Committee-term UI remains a preview. Payment return alone is not proof of subscription activation.
