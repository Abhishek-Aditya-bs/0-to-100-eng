/*
Problem 73: Find All Duplicates in an Array  [Arrays & Hashing | Medium]
LeetCode: 442 - https://leetcode.com/problems/find-all-duplicates-in-an-array/

--- PROBLEM STATEMENT ---
Given an integer array nums of length n where all integers are in the range [1, n] and each
integer appears once or twice, return an array of all the integers that appear twice.
You must write an algorithm that runs in O(n) time and uses only O(1) extra space (the output
array does not count as extra space).

Constraints:
  n == nums.length,  1 <= n <= 10^5,  1 <= nums[i] <= n.

Example:
  Input:  nums = [4,3,2,7,8,2,3,1]
  Output: [2,3]

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The straightforward solution counts occurrences with a HashMap (or boolean/int array of size n+1),
then collects keys seen twice. That is O(n) time but O(n) extra space, which violates the O(1) extra
space requirement. Sorting and scanning neighbors is another option but costs O(n log n) time.

--- OPTIMAL (how I'd explain it in an interview) ---
Because values lie in [1, n], the array can index itself. For each value v = abs(nums[i]), jump to
index v-1 and negate the value there as a "visited" mark. If that slot is already negative, v has been
seen before, so v is a duplicate — add it to the result. Negation encodes the "seen" bit in-place,
giving O(1) extra space and a single O(n) pass. Use abs() when reading because earlier steps may have
flipped the sign of the current cell.
*/

import java.util.*;

class FindAllDuplicatesInAnArray {

    static List<Integer> findDuplicates(int[] nums) {
        List<Integer> result = new ArrayList<>();
        for (int i = 0; i < nums.length; i++) {
            int v = Math.abs(nums[i]); // current value (sign may be flipped already)
            int idx = v - 1;           // index this value maps to (values are 1..n)
            if (nums[idx] < 0) {
                result.add(v);         // slot already marked -> v is a duplicate
            } else {
                nums[idx] = -nums[idx]; // mark v as seen by negating its home slot
            }
        }
        return result;
    }

    public static void main(String[] args) {
        System.out.println(findDuplicates(new int[]{4, 3, 2, 7, 8, 2, 3, 1})); // [2, 3]
        System.out.println(findDuplicates(new int[]{1, 1, 2}));                // [1]
    }
}

/* COMPLEXITY: Time O(n), Space O(1) extra (output excluded).  TIPS/GOTCHAS: Always read with abs()
   since the cell you visit may have been negated earlier; this mutates the input array. */
