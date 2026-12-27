/*
 * Problem 23: Split Array With Same Average  [2-D Dynamic Programming | Hard]
 * LeetCode: 805 - https://leetcode.com/problems/split-array-with-same-average/
 *
 * --- PROBLEM STATEMENT ---
 * Given an integer array nums, move each element into one of two arrays A and B such
 * that both A and B are NON-EMPTY and average(A) == average(B). Return true if such a
 * split is possible, otherwise false. average(arr) = sum(arr) / length(arr).
 * Constraints: 1 <= nums.length <= 30; 0 <= nums[i] <= 10000.
 * Example:
 *   Input:  nums = [1,2,3,4,5,6,7,8]
 *   Output: true   (e.g. A=[1,4,5,8], B=[2,3,6,7], both average 4.5)
 *
 * --- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
 * Try every way to partition the n elements into two non-empty groups and check whether
 * the two group averages match. Since each element goes to A or B, that's 2^n
 * assignments; for n = 30 that's ~10^9, too slow, and floating averages risk precision
 * errors. So brute force is exponential O(2^n) time and impractical at the limit.
 *
 * --- OPTIMAL (how I'd explain it in an interview) ---
 * Algebra removes the division: if A has k elements summing to sA, then average(A) ==
 * overall average means sA = totalSum * k / n. So I only need to find a subset of some
 * size k (1 <= k <= n/2) whose sum equals totalSum*k/n exactly (it must divide cleanly).
 * I track reachable subset sums grouped by subset size using a boolean DP: dp[k] is the
 * set of sums achievable with exactly k chosen elements. I iterate items, updating the
 * size buckets, and for each valid k check whether the required exact sum is reachable.
 * Only sizes up to n/2 are needed (B is the complement). This is pseudo-polynomial:
 * O(n^2 * totalSum) time using bitset-style boolean tables.
 */

import java.util.HashSet;
import java.util.Set;

class SplitArrayWithSameAverage {

    public boolean splitArraySameAverage(int[] nums) {
        int n = nums.length;
        if (n == 1) return false; // can't split into two non-empty arrays

        int total = 0;
        for (int x : nums) total += x;

        // sums[k] = set of achievable sums using exactly k elements.
        // We only need subset sizes 1..n/2 (the other side is the complement).
        Set<Integer>[] sums = new HashSet[n / 2 + 1];
        for (int k = 0; k <= n / 2; k++) sums[k] = new HashSet<>();
        sums[0].add(0); // empty subset: size 0, sum 0

        // 0/1 knapsack over subset SIZES. Iterate sizes downward so each number is
        // used at most once per built subset.
        for (int x : nums) {
            for (int k = Math.min(n / 2, sums.length - 1); k >= 1; k--) {
                for (int prev : sums[k - 1]) {
                    sums[k].add(prev + x);
                }
            }
        }

        // For each candidate size k of group A, the required sum to match averages is
        // total*k/n. If that divides evenly AND is reachable with exactly k elements,
        // a valid split exists.
        for (int k = 1; k <= n / 2; k++) {
            if (total * k % n != 0) continue;       // average can't be equal otherwise
            int need = total * k / n;
            if (sums[k].contains(need)) return true;
        }
        return false;
    }

    public static void main(String[] args) {
        SplitArrayWithSameAverage sol = new SplitArrayWithSameAverage();

        System.out.println("Test 1 -> " + sol.splitArraySameAverage(
                new int[]{1, 2, 3, 4, 5, 6, 7, 8})); // expected true

        System.out.println("Test 2 -> " + sol.splitArraySameAverage(
                new int[]{3, 1})); // expected false
    }
}

/* COMPLEXITY: Time O(n^2 * total) (sizes x sums), Space O(n * total). For n=30 this is
 * fine. TIPS/GOTCHAS: Never compare floating averages -> use the integer identity
 * sA = total*k/n and require total*k % n == 0. Only enumerate sizes up to n/2. */
