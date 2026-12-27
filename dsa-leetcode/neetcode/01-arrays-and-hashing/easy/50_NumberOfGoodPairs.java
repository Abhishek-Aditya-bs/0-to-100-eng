/*
Problem 50: Number of Good Pairs  [Arrays & Hashing | Easy]
LeetCode: 1512 - https://leetcode.com/problems/number-of-good-pairs/

--- PROBLEM STATEMENT ---
Given an integer array nums, return the number of GOOD pairs. A pair (i, j) is
good if nums[i] == nums[j] and i < j.

Constraints:
- 1 <= nums.length <= 100
- 1 <= nums[i] <= 100

Example:
  Input:  nums = [1, 2, 3, 1, 1, 3]
  Output: 4
  (good pairs: (0,3),(0,4),(3,4) for value 1; (2,5) for value 3)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Check every pair of indices (i, j) with i < j using two nested loops and increment
a counter whenever nums[i] == nums[j]. This directly mirrors the definition and is
easy to reason about, but it costs O(n^2) time and O(1) space.

--- OPTIMAL (how I'd explain it in an interview) ---
The key combinatorial insight: if a value occurs c times, it contributes
c*(c-1)/2 good pairs (choose 2 of its positions). Even better as a single streaming
pass: when I reach an element, every earlier equal element forms a new good pair
with it, so I add the running count of that value seen so far to the answer, then
increment its count. With bounded values I use a fixed-size count array. O(n) time,
O(1) extra space.
*/

class NumberOfGoodPairs {

    static int numIdenticalPairs(int[] nums) {
        int[] seen = new int[101]; // values are 1..100
        int good = 0;
        for (int v : nums) {
            // Each previously-seen equal element pairs with the current one.
            good += seen[v];
            // Record this occurrence for future elements.
            seen[v]++;
        }
        return good;
    }

    public static void main(String[] args) {
        System.out.println(numIdenticalPairs(new int[]{1, 2, 3, 1, 1, 3})); // 4
        System.out.println(numIdenticalPairs(new int[]{1, 1, 1, 1}));       // 6
    }
}

/* COMPLEXITY: Time O(n), Space O(1) (bounded value range).
   TIPS/GOTCHAS: Adding the running count BEFORE incrementing gives the c*(c-1)/2 formula for free. */
