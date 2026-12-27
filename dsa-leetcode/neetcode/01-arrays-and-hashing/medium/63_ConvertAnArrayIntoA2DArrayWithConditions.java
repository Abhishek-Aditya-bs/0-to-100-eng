/*
Problem 63: Convert an Array Into a 2D Array With Conditions  [Arrays & Hashing | Medium]
LeetCode: 2610 - https://leetcode.com/problems/convert-an-array-into-a-2d-array-with-conditions/

--- PROBLEM STATEMENT ---
You are given an integer array nums. Create a 2D array satisfying:
  1) The 2D array contains ONLY the elements of nums.
  2) Each row contains DISTINCT integers.
  3) The number of rows is MINIMAL.
Return any 2D array satisfying these conditions.
Constraints: 1 <= nums.length <= 200; 1 <= nums[i] <= nums.length.

Worked example:
    Input:  nums = [1,3,4,1,2,3,1]
    Output: [[1,3,4,2],[1,3],[1]]
    (Value 1 appears 3 times so we need at least 3 rows; each row holds distinct values.)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Repeatedly scan the remaining numbers and greedily build one row by adding values not already
in the current row, removing them as you go, then start a fresh row and repeat until empty.
This works but repeatedly scanning the list is roughly O(n^2). It also requires bookkeeping to
mark consumed elements. Correct, but we can place each element directly.

--- OPTIMAL (how I'd explain it in an interview) ---
The number of rows equals the MAXIMUM frequency of any value, because each occurrence of a value
must go on a different row. So I count frequencies; the k-th occurrence (0-indexed) of a value
goes onto row k. I keep a frequency map and append each number to row = (count of that number
seen so far), creating new rows on demand. One pass over nums.
*/

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

class ConvertAnArrayIntoA2DArrayWithConditions {

    public List<List<Integer>> findMatrix(int[] nums) {
        List<List<Integer>> result = new ArrayList<>();
        // tracks how many times each value has already been placed
        Map<Integer, Integer> seen = new HashMap<>();

        for (int num : nums) {
            // the k-th occurrence of num must go on row index k
            int row = seen.getOrDefault(num, 0);
            if (row == result.size()) {
                result.add(new ArrayList<>()); // need a new row for this occurrence
            }
            result.get(row).add(num);          // place num on its dedicated row
            seen.put(num, row + 1);            // next occurrence goes one row lower
        }
        return result;
    }

    public static void main(String[] args) {
        ConvertAnArrayIntoA2DArrayWithConditions s = new ConvertAnArrayIntoA2DArrayWithConditions();
        System.out.println(s.findMatrix(new int[]{1, 3, 4, 1, 2, 3, 1})); // [[1,3,4,2],[1,3],[1]]
        System.out.println(s.findMatrix(new int[]{1, 2, 3, 4}));          // [[1,2,3,4]]
    }
}

/* COMPLEXITY: Time O(n), Space O(n) (output plus the frequency map).
   TIPS/GOTCHAS: The row count equals the max frequency; placing the k-th copy on row k
   guarantees distinct rows AND minimal rows in a single pass. */
