/*
Problem 35: Find Pivot Index  [Arrays & Hashing | Easy]
LeetCode: 724 - https://leetcode.com/problems/find-pivot-index/

--- PROBLEM STATEMENT ---
Given an array of integers nums, calculate the pivot index of this array. The pivot
index is the index where the sum of all the numbers strictly to the left of the
index is equal to the sum of all the numbers strictly to the right of the index. If
the index is on the left edge, the left sum is 0 (no elements). The same applies to
the right edge. Return the leftmost pivot index. If no such index exists, return -1.

Constraints:
- 1 <= nums.length <= 10^4
- -1000 <= nums[i] <= 1000

Example:
  Input:  nums = [1,7,3,6,5,6]
  Output: 3     (left sum 1+7+3 = 11 equals right sum 5+6 = 11)
  Input:  nums = [1,2,3]
  Output: -1
  Input:  nums = [2,1,-1]
  Output: 0     (left sum = 0 equals right sum 1+(-1) = 0)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
For each candidate index I could sum everything to its left and everything to its
right with two inner loops, then compare. Computing both sides per index is O(n)
work repeated for n indices, giving O(n^2) overall. It's intuitive but recomputes
overlapping prefix sums many times.

--- OPTIMAL (how I'd explain it in an interview) ---
The key insight is prefix sums: I compute the total sum once, then walk left to
right maintaining a running leftSum. At index i the right sum equals
total - leftSum - nums[i]. Whenever leftSum equals that right sum I've found the
pivot and return i (the first such i is leftmost). This is a single O(n) pass with
O(1) extra space.
*/

class FindPivotIndex {
    public int pivotIndex(int[] nums) {
        int total = 0; // sum of the entire array
        for (int n : nums) total += n;

        int leftSum = 0; // sum strictly to the left of index i
        for (int i = 0; i < nums.length; i++) {
            // Right sum is everything except the left part and nums[i] itself.
            int rightSum = total - leftSum - nums[i];
            if (leftSum == rightSum) {
                return i; // first balanced index => leftmost pivot
            }
            leftSum += nums[i]; // include current element before moving right
        }
        return -1; // no pivot found
    }

    public static void main(String[] args) {
        FindPivotIndex sol = new FindPivotIndex();
        System.out.println(sol.pivotIndex(new int[]{1,7,3,6,5,6})); // 3
        System.out.println(sol.pivotIndex(new int[]{1,2,3}));       // -1
        System.out.println(sol.pivotIndex(new int[]{2,1,-1}));      // 0
    }
}

/* COMPLEXITY: Time O(n), Space O(1).
   TIPS/GOTCHAS: rightSum = total - leftSum - nums[i] avoids a second loop; remember edges have an
   empty side summing to 0, and values can be negative. */
