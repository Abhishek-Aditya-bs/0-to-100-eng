/*
Problem 01: Handshakes That Don't Cross  [1-D Dynamic Programming | Hard]
LeetCode: 1259 - https://leetcode.com/problems/handshakes-that-dont-cross/

--- PROBLEM STATEMENT ---
There are an even number of people numPeople standing in a circle, numbered 0..numPeople-1
clockwise. Each person shakes hands with exactly one other person such that none of the
handshakes (chords across the circle) cross each other. Return the number of ways these
handshakes can occur, modulo 1e9 + 7.

Constraints:
  - 2 <= numPeople <= 1000
  - numPeople is even.

Example:
  Input: numPeople = 4
  Output: 2
  (Person 0 shakes with 1 and 2 with 3; OR 0 with 3 and 1 with 2. The crossing pairing is invalid.)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The naive idea is to try every possible perfect matching of the 2n people and check whether
any two chords cross, counting only the non-crossing ones. The number of perfect matchings is
(2n-1)!! which grows factorially, so enumerating them is astronomically expensive and
infeasible even for moderate n. This is clearly exponential time, so it only works for the
tiniest inputs and gives no real path to the constraint of 1000 people.

--- OPTIMAL (how I'd explain it in an interview) ---
Fix person 0. Whoever 0 shakes hands with must split the circle so that an EVEN number of
people sit on each side (otherwise someone on a side is stuck with no non-crossing partner).
If 0 shakes with the person 2i+1 positions away, the left arc has 2i people and the right arc
has the rest. The two arcs are independent subproblems, so dp[n] = sum over i of
dp[i] * dp[n-1-i] where n is the number of PAIRS. This is exactly the Catalan number recurrence,
solvable in O(n^2) with modular arithmetic.
*/

class HandshakesThatDontCross {
    static final int MOD = 1_000_000_007;

    public int numberOfWays(int numPeople) {
        int n = numPeople / 2; // number of handshake pairs (Catalan index)
        // dp[k] = number of non-crossing matchings for k pairs (2k people).
        long[] dp = new long[n + 1];
        dp[0] = 1; // empty set of people: exactly one way (do nothing)

        for (int k = 1; k <= n; k++) {
            // Person 0 pairs with someone, splitting remaining people into a left arc of
            // i pairs and a right arc of (k-1-i) pairs.
            for (int i = 0; i < k; i++) {
                dp[k] = (dp[k] + dp[i] * dp[k - 1 - i]) % MOD;
            }
        }
        return (int) dp[n];
    }

    public static void main(String[] args) {
        HandshakesThatDontCross s = new HandshakesThatDontCross();
        System.out.println(s.numberOfWays(4)); // 2
        System.out.println(s.numberOfWays(6)); // 5
        System.out.println(s.numberOfWays(8)); // 14
    }
}

/* COMPLEXITY: Time O(n^2), Space O(n) where n = numPeople/2.
   TIPS/GOTCHAS: This is the Catalan number C(n); each split MUST leave an even count on both
   sides, which is why we iterate over pairs not individuals. Keep multiplication in long before % MOD. */
