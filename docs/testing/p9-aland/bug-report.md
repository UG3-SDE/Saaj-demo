# Assigned club leader cannot delete an announcement from the club page

| Field | Value |
|---|---|
| Found by | Aland Seerwan, S02 “Leader deletes an outdated announcement”, system-level acceptance testing |
| Requirement | US-06 AC2 in the [P2 requirements](../../requirements/P2_UKH_Connect_Submission.pdf) |
| Commit tested | `6d2212d59a209718a902cc4987bc1038ab740c97` |
| Environment | Java 21, Spring Boot dev profile, PostgreSQL 16, synthetic demo data |
| Severity | Major. An assigned leader cannot complete the required deletion workflow. |
| Priority | High (proposed). US-06 is a Must requirement. |
| Status | Open locally, reproduced twice. Pending team review and GitHub submission. |

The reproduction applies to the team repository revision above. Saaj-demo at `92ab585a5d27bb9aa18e70c0323acb539909341b` has a React Delete control and a backend deletion endpoint. The two recorded HTML responses are from the team revision.

## Steps to reproduce

1. Start the application with the dev profile against a fresh disposable database containing the demo fixtures.
2. As test setup, insert one ordinary announcement into that database. Use the following SQL once.
   ```sql
   INSERT INTO announcements (club_id, title, body, created_at)
   SELECT club_id, 'Friday screening', 'Meet at six.', localtimestamp
   FROM clubs WHERE name = 'UKH Movie Club';
   ```
3. Open Clubs and select UKH Movie Club. Choose **Demo organizer** in the student selector and click **Switch Student**. Verify the **Club Leader** badge and the announcement title.
4. Attempt to delete “Friday screening” from the club page and confirm the deletion. Repeat step 3 in a fresh session to verify the outcome.

## Expected result

The assigned leader can select Delete, confirm and permanently remove the announcement, as specified by US-06 AC2.

## Actual result

The club page returned HTTP 200 and showed the title and body. Its only buttons were Switch Student, Leave Club and Save Changes (for the club details). The announcement had no Delete button or link, so the leader could not reach confirmation. The same post appeared in the second session. Both responses are recorded in the [execution evidence](evidence.txt).
