/*
Problem 50: Maximal Score After Applying K Operations  [Greedy | Medium]
LeetCode: 2530 - https://leetcode.com/problems/maximal-score-after-applying-k-operations/

--- PROBLEM STATEMENT ---
You are given a 0-indexed integer array `nums` and an integer `k`. Your score starts at 0. In one
operation you: choose an index i, add nums[i] to your score, then REPLACE nums[i] with
ceil(nums[i] / 3). You perform exactly k operations. Return the maximum possible score.
Constraints: 1 <= nums.length, k <= 10^5, 1 <= nums[i] <= 10^9.
Example: Input nums = [10,10,10,10,10], k = 5 -> Output 50
  (each operation takes a 10; the largest current value is always 10 for the first 5 picks).

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
A naive approach scans the whole array each of the k operations to find the current maximum, adds
it, and replaces it — that is O(k * n). With both k and n up to 10^5 that is 10^10 operations,
too slow. Trying all sequences of index choices is even worse (exponential).

--- OPTIMAL (how I'd explain it in an interview) ---
We always want to grab the current LARGEST element (greedy: bigger contributions are better and
each pick only shrinks a value, so deferring never helps). Use a max-heap of the values. For each
of the k operations, pop the max, add it to the score, push back ceil(value/3) = (value + 2) / 3.
Each heap op is O(log n), giving O(n + k log n) total. Use long for the score to avoid overflow.
*/

import java.util.PriorityQueue;
import java.util.Collections;

class MaximalScoreAfterApplyingKOperations {
    static long maxKelements(int[] nums, int k) {
        // max-heap of the current values
        PriorityQueue<Integer> heap = new PriorityQueue<>(Collections.reverseOrder());
        for (int v : nums) heap.offer(v);

        long score = 0;
        for (int i = 0; i < k; i++) {
            int top = heap.poll();           // greedily take the current largest value
            score += top;                    // add it to the running score
            heap.offer((top + 2) / 3);       // ceil(top/3) pushed back for possible reuse
        }
        return score;
    }

    public static void main(String[] args) {
        System.out.println(maxKelements(new int[]{10, 10, 10, 10, 10}, 5)); // 50
        System.out.println(maxKelements(new int[]{1, 10, 3, 3, 3}, 3));     // 17 (10 + 4 + 3)
    }
}

/* COMPLEXITY: Time O(n + k log n), Space O(n).
   TIPS/GOTCHAS: ceil(x/3) for positive ints is (x + 2) / 3 in integer math. Score can exceed int
   range (up to ~10^5 * 10^9), so accumulate in a long. Greedy picking the max each step is optimal
   because values only decrease, never grow. */
