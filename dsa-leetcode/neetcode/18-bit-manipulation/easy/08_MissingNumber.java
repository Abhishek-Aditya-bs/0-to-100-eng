/*
Problem 08: Missing Number  [Bit Manipulation | Easy]
LeetCode: 268 - https://leetcode.com/problems/missing-number/

--- PROBLEM STATEMENT ---
Given an array `nums` containing n distinct numbers in the range [0, n], return
the only number in the range that is missing from the array.

Constraints:
  - n == nums.length
  - 1 <= n <= 10^4
  - 0 <= nums[i] <= n
  - All the numbers of nums are unique.

Example:
  Input:  nums = [3,0,1]
  Output: 2
  Explanation: n = 3; numbers in [0,3] are {0,1,2,3}; 2 is missing.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Put all array values into a HashSet, then scan i from 0 to n and return the
first i not in the set. That is O(n) time but O(n) extra space. A sort-based
variant checks for the first index where nums[i] != i (O(n log n), O(1) space).

--- OPTIMAL (how I'd explain it in an interview) ---
Two clean O(n)/O(1) tricks. (1) Math: the expected sum of 0..n is n*(n+1)/2;
subtract the actual array sum to get the missing value. (2) XOR: XOR all indices
0..n together with all array values; every present number cancels with its index
and only the missing number remains. XOR avoids any overflow risk that summation
could (theoretically) cause, so I'll use it here.
*/

class MissingNumber {
    static int missingNumber(int[] nums) {
        int n = nums.length;
        int xor = n;                    // start with the index n (no element at index n)
        for (int i = 0; i < n; i++) {
            xor ^= i ^ nums[i];         // fold in index i and value nums[i]
        }
        return xor;                     // surviving value is the missing number
    }

    public static void main(String[] args) {
        System.out.println(missingNumber(new int[]{3, 0, 1}));       // 2
        System.out.println(missingNumber(new int[]{0, 1}));          // 2
        System.out.println(missingNumber(new int[]{9,6,4,2,3,5,7,0,1})); // 8
    }
}

/* COMPLEXITY: Time O(n), Space O(1).
   TIPS/GOTCHAS: XOR pairs each index with its matching value; seed the
   accumulator with n since index n has no element. Sum trick also works but
   watch for overflow on very large n (use long). */
