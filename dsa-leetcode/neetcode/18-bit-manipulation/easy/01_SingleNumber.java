/*
Problem 01: Single Number  [Bit Manipulation | Easy]
LeetCode: 136 - https://leetcode.com/problems/single-number/

--- PROBLEM STATEMENT ---
Given a non-empty array of integers `nums`, every element appears twice except
for one. Find that single one. You must implement a solution with linear time
complexity and use only constant extra space.

Constraints:
  - 1 <= nums.length <= 3 * 10^4
  - -3 * 10^4 <= nums[i] <= 3 * 10^4
  - Each element appears twice except for one element which appears once.

Example:
  Input:  nums = [4,1,2,1,2]
  Output: 4   (1 and 2 cancel out, 4 remains)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The naive idea is to use a HashMap (or HashSet) counting occurrences of each
number, then scan the map for the entry with count 1. That is O(n) time but
O(n) extra space. Alternatively, sort the array and check adjacent pairs, which
is O(n log n) time and O(1) extra space if sorting in place. Neither meets the
"linear time AND constant space" requirement together.

--- OPTIMAL (how I'd explain it in an interview) ---
XOR is the key. XOR has two properties: x ^ x = 0 and x ^ 0 = x, and it is
commutative/associative. So XOR-ing every element together cancels all the
paired numbers to 0, leaving only the unique element behind. One pass, a single
accumulator variable -> O(n) time, O(1) space.
*/

class SingleNumber {
    static int singleNumber(int[] nums) {
        int acc = 0;            // XOR accumulator starts at identity 0
        for (int n : nums) {
            acc ^= n;           // pairs cancel (x^x=0); unique survives
        }
        return acc;
    }

    public static void main(String[] args) {
        System.out.println(singleNumber(new int[]{4, 1, 2, 1, 2})); // 4
        System.out.println(singleNumber(new int[]{2, 2, 1}));        // 1
    }
}

/* COMPLEXITY: Time O(n), Space O(1).
   TIPS/GOTCHAS: Works only because every other element appears exactly twice;
   if some appeared 3 times you'd need a different bit-counting trick. */
