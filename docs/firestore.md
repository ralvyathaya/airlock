# Approved contracts

Android and Web use the same Firebase project and email/password account. A client lists contracts by querying `documents` with `ownerUid` equal to the current Firebase Auth UID.

| Field | Value |
| --- | --- |
| `schemaVersion` | Integer `1` |
| `id` | UUID, also used as the Firestore document ID |
| `ownerUid` | Auth UID of the account that synced the excerpt |
| `title` | Non-sensitive display title |
| `sanitizedText` | The exact text approved in the Android review |
| `redactionCount` | Number of placeholder occurrences in the approved excerpt |
| `status` | `approved` |
| `approvedForSync` | `true` |
| `createdAt`, `updatedAt` | Server timestamps |

The Android client creates an immutable approved snapshot. It uses the same ID when retrying. Firestore rules validate ownership and the shape of new documents. The user's review determines whether the text is ready to share.
