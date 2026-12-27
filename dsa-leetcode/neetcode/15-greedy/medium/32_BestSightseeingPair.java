/*
Problem 32: Best Sightseeing Pair  [Greedy | Medium]
LeetCode: 1014 - https://leetcode.com/problems/best-sightseeing-pair/

--- PROBLEM STATEMENT ---
You are given an integer array values where values[i] represents the value of the i-th
sightseeing spot. Two spots i and j have a distance j - i between them. The score of a
pair (i < j) of sightseeing spots is values[i] + values[j] + i - j: the sum of the values
of the spots, minus the distance between them. Return the maximum score of a pair of
sightseeing spots.

Constraints:
- 2 <= values.length <= 5 * 10^4
- 1 <= values[i] <= 1000

Example:
Input: values = [8,1,5,2,6]
Output: 11
Explanation: i = 0, j = 2: 8 + 5 + 0 - 2 = 11.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Try every ordered pair (i, j) with i < j and compute values[i] + values[j] + i - j, keeping
the maximum. That is O(n^2) time and O(1) space. For n up to 50,000 this is 2.5 billion
operations and will time out, so we need a single-pass idea.

--- OPTIMAL (how I'd explain it in an interview) ---
Rewrite the score as (values[i] + i) + (values[j] - j). The first term depends only on i,
the second only on j. So as we sweep j from left to right, we just need the best
(values[i] + i) seen among indices i < j. Maintain a running max of values[i] + i; at each j,
answer candidate = best + (values[j] - j), then update best. One pass, O(n) time, O(1) space.
*/

class BestSightseeingPair {

    public int maxScoreSightseeingPair(int[] values) {
        // best = max over i seen so far of (values[i] + i)
        int best = values[0] + 0;
        int answer = Integer.MIN_VALUE;

        for (int j = 1; j < values.length; j++) {
            // pair (i, j): best already encodes the strongest left endpoint < j
            answer = Math.max(answer, best + values[j] - j);
            // update best to include the current index as a future left endpoint
            best = Math.max(best, values[j] + j);
        }
        return answer;
    }

    public static void main(String[] args) {
        BestSightseeingPair sol = new BestSightseeingPair();
        System.out.println(sol.maxScoreSightseeingPair(new int[]{8, 1, 5, 2, 6})); // 11
        System.out.println(sol.maxScoreSightseeingPair(new int[]{1, 2}));          // 2
    }
}

/* COMPLEXITY: Time O(n), Space O(1).
   TIPS/GOTCHAS: Split the expression into i-only and j-only parts; carry the best i-part forward. */
