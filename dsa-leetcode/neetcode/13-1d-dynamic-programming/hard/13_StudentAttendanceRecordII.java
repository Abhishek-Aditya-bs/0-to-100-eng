/*
Problem 13: Student Attendance Record II  [1-D Dynamic Programming | Hard]
LeetCode: 552 - https://leetcode.com/problems/student-attendance-record-ii/

--- PROBLEM STATEMENT ---
An attendance record of length n is a string where each character is 'A' (Absent),
'L' (Late), or 'P' (Present). A record is REWARDABLE if it contains:
  - strictly fewer than 2 'A' (at most one absence) total, AND
  - never 3 or more consecutive 'L' (no run of 3 lates).
Return the number of distinct rewardable records of length n, modulo 10^9 + 7.

Constraints:
  - 1 <= n <= 10^5

Example:
  Input:  n = 2
  Output: 8
  Explanation: All 9 length-2 strings except "LL" wait -- actually all except records with
               2+ A or 3+ L. For n=2 only "AA" is invalid, giving 9 - 1 = 8.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Enumerate all 3^n possible records and count how many satisfy both rules (at most one 'A',
no run of three 'L's). This is exponential in n; for n up to 10^5 it is hopelessly slow. Even
generating one string of that length per candidate is impossible.

--- OPTIMAL (how I'd explain it in an interview) ---
Use DP over the string position with a small state = (number of A's used so far in {0,1},
number of trailing consecutive L's in {0,1,2}). That's only 2 * 3 = 6 states. From each state,
appending 'P' resets the L-run to 0; appending 'L' increments the L-run (forbidden once it
reaches 3); appending 'A' moves A-count from 0 to 1 (forbidden if already 1) and resets the
L-run. We iterate n times, transitioning the 6 state-counts, all under modulo. The answer is
the sum of all states after n steps. This is O(n) time, O(1) space.
*/

class StudentAttendanceRecordII {

    private static final int MOD = 1_000_000_007;

    public int checkRecord(int n) {
        // dp[a][l] = number of valid records so far with `a` total A's and `l` trailing L's.
        // a in {0,1}, l in {0,1,2}
        long[][] dp = new long[2][3];
        dp[0][0] = 1; // empty record: 0 A's, 0 trailing L's

        for (int step = 0; step < n; step++) {
            long[][] next = new long[2][3];
            for (int a = 0; a < 2; a++) {
                for (int l = 0; l < 3; l++) {
                    long cur = dp[a][l];
                    if (cur == 0) continue;
                    // Append 'P': A-count unchanged, trailing L resets to 0.
                    next[a][0] = (next[a][0] + cur) % MOD;
                    // Append 'A': only if no A used yet; A-count -> 1, trailing L resets to 0.
                    if (a == 0) next[1][0] = (next[1][0] + cur) % MOD;
                    // Append 'L': only if current trailing L < 2 (would become 3 -> invalid).
                    if (l < 2) next[a][l + 1] = (next[a][l + 1] + cur) % MOD;
                }
            }
            dp = next;
        }

        // Sum over all valid end states.
        long ans = 0;
        for (int a = 0; a < 2; a++)
            for (int l = 0; l < 3; l++)
                ans = (ans + dp[a][l]) % MOD;
        return (int) ans;
    }

    public static void main(String[] args) {
        StudentAttendanceRecordII s = new StudentAttendanceRecordII();
        System.out.println(s.checkRecord(1)); // 3  (P, A, L)
        System.out.println(s.checkRecord(2)); // 8
        System.out.println(s.checkRecord(10101)); // 183236316
    }
}

/* COMPLEXITY: Time O(n), Space O(1) (constant 6-state arrays).
   TIPS/GOTCHAS: Take modulo on every addition to avoid overflow. The whole trick is recognizing
   the tiny (A-count, trailing-L-run) state space; matrix exponentiation can push this to O(log n). */
