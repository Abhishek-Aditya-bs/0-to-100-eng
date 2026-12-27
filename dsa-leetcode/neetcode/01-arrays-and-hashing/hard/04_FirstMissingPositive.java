/*
Problem 04: First Missing Positive  [Arrays & Hashing | Hard]
LeetCode: 41 - https://leetcode.com/problems/first-missing-positive/

--- PROBLEM STATEMENT ---
Given an unsorted integer array nums, return the smallest positive integer that is
NOT present in nums. You must run in O(n) time and use O(1) auxiliary space.
Constraints: 1 <= nums.length <= 10^5; -2^31 <= nums[i] <= 2^31 - 1.

Example:
  Input:  nums = [3,4,-1,1]
  Output: 2   (1 is present, 2 is missing)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The simplest idea: dump all values into a HashSet, then loop i = 1, 2, 3, ... and
return the first i not in the set. This is O(n) time but uses O(n) extra space,
violating the O(1)-space requirement. A sort-based variant (sort, then scan for the
first gap) is O(n log n) time and also fails the time bound.

--- OPTIMAL (how I'd explain it in an interview) ---
Key insight: the answer is always in [1, n+1]; values <=0 or > n are irrelevant.
Use the array itself as a hash table via cycle sort — repeatedly swap each value v
in [1, n] to its "home" index v-1, until the slot already holds the right value or
the value is out of range. After placement, scan: the first index i where
nums[i] != i+1 gives answer i+1; if all match, the answer is n+1. Each element is
moved to its home at most once, so this is O(n) time and O(1) space.
*/

class FirstMissingPositive {

    public int firstMissingPositive(int[] nums) {
        int n = nums.length;

        // Cycle sort: put value v (1<=v<=n) at index v-1.
        for (int i = 0; i < n; i++) {
            // Keep swapping until nums[i] is out of range or already home,
            // or its target slot already holds the correct value (avoids infinite loop on dups).
            while (nums[i] > 0 && nums[i] <= n && nums[nums[i] - 1] != nums[i]) {
                int target = nums[i] - 1;   // home index for value nums[i]
                int tmp = nums[target];     // swap nums[i] into its home
                nums[target] = nums[i];
                nums[i] = tmp;
            }
        }

        // First index not holding i+1 reveals the missing positive.
        for (int i = 0; i < n; i++) {
            if (nums[i] != i + 1) return i + 1;
        }
        // Array is a permutation of 1..n, so the smallest missing is n+1.
        return n + 1;
    }

    public static void main(String[] args) {
        FirstMissingPositive s = new FirstMissingPositive();
        System.out.println("Test 1: " + s.firstMissingPositive(new int[]{1, 2, 0}));       // 3
        System.out.println("Test 2: " + s.firstMissingPositive(new int[]{3, 4, -1, 1}));   // 2
        System.out.println("Test 3: " + s.firstMissingPositive(new int[]{7, 8, 9, 11, 12}));// 1
    }
}

/* COMPLEXITY: Time O(n) (each value reaches its home at most once), Space O(1) in-place.
   TIPS/GOTCHAS: The answer is bounded by [1, n+1]. The swap condition
   nums[nums[i]-1] != nums[i] is essential to stop infinite loops on duplicates. */
