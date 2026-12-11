# P9 Part B · Aland Seerwan · Team SAAJ

Tested on 11 December 2026 against team main at `6d2212d59a209718a902cc4987bc1038ab740c97`, plus the uncommitted test files. The original test results below are for the team repository. The five JUnit methods also ran on Saaj-demo at base revision `92ab585a5d27bb9aa18e70c0323acb539909341b`, with seven passing cases. The system-level observations below are for the team revision only. The five JUnit methods use public constructors, methods and getters. The three club ID inputs run separately, giving seven JUnit cases.

## Automated black-box unit tests

| Test ID | User story | Method and technique | Input or action | Expected result | Actual result | Status |
|---|---|---|---|---|---|---|
| U01 | US-06 | `updateChangesTitleAndBodyAndPreservesClubIdAndCreationTime` · normal operation | For club 7, change “Practice” / “Meet on Friday.” to “New practice time” / “Meet on Saturday.” | Both fields change. Club ID and original timestamp stay equal. | Both new strings matched. Club ID remained 7 and the timestamps matched. | Pass |
| U02 | US-06 | `constructorRejectsNonPositiveClubId` · boundary and invalid partition | Construct with club ID 0, −1 or −10 and valid content. | Each construction throws `IllegalArgumentException`. | Expected exception for all three IDs. | Pass |
| U03 | US-06 | `updateWithEmptyBodyThrowsAndPreservesOriginalContent` · error and state preservation | Replace “Practice” / “Meet on Friday.” with “New practice time” / an empty string. | Reject the edit and preserve both original fields. | Expected exception. Both original strings matched after the call. | Pass |
| U04 | US-06 | `constructorAcceptsSmallestClubIdAndSingleCharacterContent` · lower valid boundary | Construct with ID 1, title “A” and body “B”. | Construction succeeds and all three values are retained. | Getters returned 1, “A” and “B”. | Pass |
| U05 | US-05 | `leaderCanSaveDescriptionAtMaximumLength` · upper valid boundary | In Jenyar’s Club module, assigned leader 2 saves a description of exactly 500 D characters. | The entire description is accepted. | The returned description matched all 500 characters. | Pass |

US-05 and US-06 are defined in the [P2 requirements](../../requirements/P2_UKH_Connect_Submission.pdf). The model-level validation limits come from the project. U05 exercises the model part of US-05 AC1. Page display and response time are outside that test.

## System-level black-box acceptance checks

These checks use the HTML returned by the running Spring Boot application and a fresh demo student session. The announcement is seeded as a precondition. Neither case counts toward the five unit methods.

| Test ID | User story | Technique | Input or action | Expected result | Actual result | Status |
|---|---|---|---|---|---|---|
| S01 | US-06 AC1 (club-page visibility only) | Positive scenario | As the Movie Club leader, open the club page containing “Friday screening” / “Meet at six.” | The saved title and body appear in the club’s announcement list. | Both strings appeared in the announcement article. | Pass |
| S02 | US-06 AC2 | User workflow | As the assigned leader, open the saved announcement and attempt to select Delete and confirm. | A Delete action presents confirmation and removes the outdated announcement. | The leader could see the post, but the page offered no Delete action. The workflow stopped before confirmation in both fresh sessions. | Fail |

S01 covers visibility of an existing post. Publishing, dashboard delivery and the two-second delivery target were not measured. See the [execution evidence](evidence.txt) and [draft issue](bug-report.md).
