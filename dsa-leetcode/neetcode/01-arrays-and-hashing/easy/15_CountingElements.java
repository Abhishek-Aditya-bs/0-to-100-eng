/*
Problem 15: Counting Elements  [Arrays & Hashing | Easy]
LeetCode: 1426 - https://leetcode.com/problems/counting-elements/
LOCKED (LeetCode Premium): statement reconstructed from public sources.

--- PROBLEM STATEMENT ---
Given an integer array arr, count how many elements x there are such that x + 1 is also
present in arr. If there are duplicates, count each occurrence separately.

Constraints:
- 1 <= arr.length <= 1000
- 0 <= arr[i] <= 1000

Example:
  Input:  arr = [1, 2, 3]        Output: 2   (1 counts because 2 exists; 2 counts because 3 exists)
  Input:  arr = [1, 1, 3, 3, 5, 5, 7, 7]  Output: 0   (no x+1 present for any x)
  Input:  arr = [1, 1, 2, 2]     Output: 2   (both 1s count because 2 exists)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
For each element x I'd scan the whole array to see whether x + 1 appears anywhere, and
if so increment the counter. Because duplicates are counted separately, every element of
arr is its own check. That is a nested loop costing O(n^2) time and O(1) extra space.
It is correct but redundantly rescans the array for each element.

--- OPTIMAL (how I'd explain it in an interview) ---
Put all values into a HashSet (or a bounded boolean/int frequency array since values are
0..1000) in one pass for O(1) membership tests. Then make a second pass over arr and, for
each element x, increment the answer whenever x + 1 is in the set. Duplicates are handled
naturally because we iterate the original array, not the set. Total O(n) time and O(n)
(or O(V)) space.
*/

import java.util.HashSet;

class CountingElements {
    public int countElements(int[] arr) {
        // Set of all distinct values for O(1) "does x+1 exist?" checks.
        HashSet<Integer> present = new HashSet<>();
        for (int n : arr) present.add(n);

        int count = 0;
        for (int x : arr) {
            // Count this occurrence iff its successor x+1 is also in the array.
            if (present.contains(x + 1)) count++;
        }
        return count;
    }

    public static void main(String[] args) {
        CountingElements sol = new CountingElements();
        System.out.println(sol.countElements(new int[]{1, 2, 3}));                 // 2
        System.out.println(sol.countElements(new int[]{1, 1, 3, 3, 5, 5, 7, 7}));  // 0
        System.out.println(sol.countElements(new int[]{1, 1, 2, 2}));              // 2
    }
}

/* COMPLEXITY: Time O(n), Space O(n).  TIPS/GOTCHAS: Iterate the ORIGINAL array (not the
   set) so duplicates are counted separately, as required. */
