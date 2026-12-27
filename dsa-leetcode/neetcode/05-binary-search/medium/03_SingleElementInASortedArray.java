/*
Problem 03: Single Element in a Sorted Array  [Binary Search | Medium]
LeetCode: 540 - https://leetcode.com/problems/single-element-in-a-sorted-array/

--- PROBLEM STATEMENT ---
You are given a sorted array nums where every element appears exactly twice, EXCEPT
one element which appears exactly once. Return that single element. Solve in O(log n)
time and O(1) space.
Constraints: 1 <= nums.length <= 10^5 ; 0 <= nums[i] <= 10^5 ; nums sorted ascending.
Example:
  Input:  nums = [1,1,2,3,3,4,4,8,8]
  Output: 2

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
XOR all elements together; pairs cancel out and the result is the single element.
Alternatively scan in steps of two and find where the pattern breaks. Both are O(n)
time, O(1) space. Correct and clean, but linear, so it doesn't meet the required
O(log n) bound.

--- OPTIMAL (how I'd explain it in an interview) ---
Before the single element, each pair starts at an EVEN index (first occurrence even,
second odd). After the single element this parity flips. Binary search over even
midpoints: force mid to be even; if nums[mid] == nums[mid+1] the pairing is still intact
to the left so the single element is to the right (lo = mid+2), otherwise it's at mid or
to its left (hi = mid). The loop converges to the single element in O(log n), O(1) space.
*/

class SingleElementInASortedArray {

    public int singleNonDuplicate(int[] nums) {
        int lo = 0, hi = nums.length - 1;
        while (lo < hi) {
            int mid = lo + (hi - lo) / 2;
            if (mid % 2 == 1) mid--;          // align mid to the even index of a candidate pair
            if (nums[mid] == nums[mid + 1]) {
                // Pair intact at even mid -> single element lies to the right.
                lo = mid + 2;
            } else {
                // Pairing broken -> single element is mid or to its left.
                hi = mid;
            }
        }
        return nums[lo]; // lo converges to the single element
    }

    public static void main(String[] args) {
        SingleElementInASortedArray s = new SingleElementInASortedArray();
        System.out.println(s.singleNonDuplicate(new int[]{1, 1, 2, 3, 3, 4, 4, 8, 8})); // 2
        System.out.println(s.singleNonDuplicate(new int[]{3, 3, 7, 7, 10, 11, 11}));     // 10
    }
}

/* COMPLEXITY: Time O(log n), Space O(1).
   TIPS/GOTCHAS: Always snap mid to an EVEN index so pair-parity logic holds; compare
   nums[mid] with nums[mid+1] (never mid-1) to keep the index safe. */
