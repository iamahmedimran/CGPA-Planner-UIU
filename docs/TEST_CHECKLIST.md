# Verification and test checklist

## Automated checks

Run `gradle testDebugUnitTest lintDebug assembleDebug` (or use the generated wrapper). Tests are located under `app/src/test`. Read the JUnit HTML/XML reports and lint output; fix failures before release. The source-preparation environment did not have an Android compiler or SDK, so these tests have been written but not run here.

Tests include all 101 marks, grade points, weighted GPA and CGPA, F and incomplete, zero-credit validation, best/latest retakes, target formula, no-history target, what-if non-mutation, prerequisites, rank/credit limit, no-curriculum fallback, CSV, JSON, duplicates and circular prerequisites.

## Manual device tests

- [ ] Launch on API 23 and API 35 (or newer supported OS). Verify no login prompts and no network needed. Check system insets on gesture and three-button navigation.
- [ ] Check all five navigation destinations and three Plan tabs in light/dark themes and large font; no controls are clipped.
- [ ] Fresh install: empty dashboard, dash GPA, no divide-by-zero, no invented curriculum.
- [ ] Save a profile: name, ID, program, required credits 120, target 3.50, suggestion limit 15. Close and reopen app; values persist.
- [ ] Add trimester T1 with test course A 3 credits A, test course B 3 credits F; GPA = 2.00; earned = 3, GPA credits = 6.
- [ ] Add T2 with B 3 credits B+; T2 GPA = 3.33; best-policy CGPA = 3.67 (3.665 displayed; formatting may round based on binary floating point), earned = 6, GPA credits = 6.
- [ ] Add T3 with A 3 credits D; best CGPA remains the same, latest CGPA = 2.17, earned = 6.
- [ ] Add T4 with A 3 credits I; latest completed A grade remains D; T4 GPA is undefined. Resolve I by editing to A; latest CGPA increases.
- [ ] Check retakes appear in course history and trimester GPA reflects its own attempted courses. Reorder trimesters, verify latest policy follows chronology.
- [ ] Delete course and trimester after confirmation; dashboard updates and persists. Cancel deletion; no changes.
- [ ] Enter marks thresholds 54/55, 57/58, 89/90, 100. Reject -1, 101, fractional marks, blank codes, zero/negative/nonfinite credits and duplicate courses in one trimester.
- [ ] Target: in a clean record with 12 credits of B, 12 planned new credits, target 3.5 → required 4.00. Target 4.0 → required 5.00, not reachable, max CGPA 3.50.
- [ ] Reject 0 planned credits; test blank target and target >4.00. Verify no-history target equals required average.
- [ ] What-if: add a hypothetical retake, verify projection changes; check Records and original CGPA never change. Edit/remove/clear scenario.
- [ ] Import the **synthetic** CSV fixture. With no grades, only DEMO-001 is eligible. Pass DEMO-001 (grade D) and confirm DEMO-002 becomes eligible. Pass DEMO-002 and confirm DEMO-003. Check credit limit and reasons.
- [ ] Create a failed core, lower grade, and blocked prerequisite. Confirm ranking failed core → improvement retakes → unlocking courses → remaining recommended terms; no blocked courses recommended.
- [ ] Set CGPA below 2.00; suggestion credit limit is capped at 9 credits (or chosen lower limit). Empty records do not trigger a probation cap.
- [ ] Remove curriculum; only failed/beneficial retakes are suggested, accompanied by prerequisite warning.
- [ ] Reject invalid CSV, duplicate normalized codes or prerequisite cycle; previously loaded curriculum remains intact.
- [ ] Create JSON backup using system file picker. Change data, restore backup after confirmation; profile, terms, attempts, grades, curriculum and settings exactly restored.
- [ ] Try a corrupted or unrelated JSON file and canceled file picker; previously saved data remains unchanged.
- [ ] Export PDF; open in PDF viewer and check summary, all records, incomplete and retake labels, disclaimer, page breaks and long titles.
- [ ] Export CSV; open in spreadsheet and verify all history rows, escaping, marks, and counted flags.
- [ ] Test file operations with no writable destination or canceled picker; app gives feedback without losing data.
- [ ] Verify About has exact developer name, affiliation, email, phone, disclaimer, no UIU logo.
- [ ] Verify merged APK permission list contains no android.permission.INTERNET; inspect release APK signature and AAB signature.
- [ ] Install signed release APK, repeat a representative save/restore/target test, and compare checksums before publishing.
