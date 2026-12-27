/*
Problem 47: Check if Array Is Sorted and Rotated  [Arrays & Hashing | Easy]
LeetCode: 1752 - https://leetcode.com/problems/check-if-array-is-sorted-and-rotated/

--- PROBLEM STATEMENT ---
Given an array nums, return true if it was originally sorted in NON-DECREASING
order and then rotated some number of positions (including possibly 0). Otherwise
return false. There may be duplicates. A rotation by k moves the first k elements
to the end (the array wraps around).

Constraints:
- 1 <= nums.length <= 100
- 1 <= nums[i] <= 100

Example:
  Input:  nums = [3, 4, 5, 1, 2]
  Output: true
  (original sorted [1,2,3,4,5] rotated to bring 3,4,5 to front)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Conceptually I could try every possible rotation amount k from 0 to n-1: for each
k, rotate the array (or index into it modularly) and check whether that rotation
is fully non-decreasing. If any rotation is sorted, return true. That's O(n^2)
time because each of n candidate rotations needs an O(n) sortedness check, with
O(1) or O(n) space depending on whether you copy.

--- OPTIMAL (how I'd explain it in an interview) ---
A sorted-then-rotated array has at most ONE place where an element is greater than
its successor (the "break point" / wrap-around seam). So I scan the array once and
count how many adjacent pairs satisfy nums[i] > nums[(i+1) % n], using modular
indexing to also compare the last element with the first. If that count is 0 the
array is already sorted; if it is exactly 1 it is a valid rotation; if it is 2 or
more, it cannot be a rotated sorted array. One pass, O(1) space.
*/

class CheckIfArrayIsSortedAndRotated {

    static boolean check(int[] nums) {
        int n = nums.length;
        int breaks = 0; // count of "descents" including the wrap-around seam
        for (int i = 0; i < n; i++) {
            // Compare each element with its next neighbour cyclically (last vs first).
            if (nums[i] > nums[(i + 1) % n]) {
                breaks++;
                // More than one descent => cannot be a single rotation of a sorted array.
                if (breaks > 1) {
                    return false;
                }
            }
        }
        // 0 descents = already sorted; 1 descent = valid rotated sort.
        return true;
    }

    public static void main(String[] args) {
        System.out.println(check(new int[]{3, 4, 5, 1, 2})); // true
        System.out.println(check(new int[]{2, 1, 3, 4}));    // false (two descents)
    }
}

/* COMPLEXITY: Time O(n), Space O(1).
   TIPS/GOTCHAS: Use (i+1)%n so the last->first wrap counts as a potential break. Duplicates are fine since the check is strict >. */
