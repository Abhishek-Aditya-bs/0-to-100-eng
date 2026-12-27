/*
Problem 17: Plus One  [Math & Geometry | Easy]
LeetCode: 66 - https://leetcode.com/problems/plus-one/

--- PROBLEM STATEMENT ---
You are given a large integer represented as an integer array digits, where each
digits[i] is the i-th digit of the number. The digits are ordered from most
significant to least significant, left to right. The big integer does not contain
any leading zero. Increment the integer by one and return the resulting array of
digits.
Constraints: 1 <= digits.length <= 100, 0 <= digits[i] <= 9, no leading zeros.

Example:
  Input: digits = [1,2,3] -> Output: [1,2,4]  (123 + 1 = 124)
  Input: digits = [9,9,9] -> Output: [1,0,0,0] (999 + 1 = 1000, array grows by 1)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
One naive idea is to parse the digit array into a numeric type (int/long/BigInteger),
add one, and convert back to a digit array. This is simple but fragile: a plain
int or long overflows for arrays up to 100 digits, forcing BigInteger and extra
conversions. Time is O(d) plus conversion overhead and it allocates intermediate
representations unnecessarily.

--- OPTIMAL (how I'd explain it in an interview) ---
Simulate grade-school addition starting from the LAST digit. If a digit is less
than 9, just increment it and return immediately - no carry propagates. If it is
9, set it to 0 and continue carrying left. If we carry past the most significant
digit (the whole array was 9s), the result needs one extra leading digit: allocate
a new array of length d+1 with a leading 1 and zeros after it. This is a single
right-to-left pass, O(d) time, O(1) extra space (aside from the rare d+1 result).
*/

class PlusOne {

    public int[] plusOne(int[] digits) {
        // Walk from the least-significant digit to the most-significant.
        for (int i = digits.length - 1; i >= 0; i--) {
            if (digits[i] < 9) {
                digits[i]++;      // no carry needed; increment and we're done
                return digits;
            }
            digits[i] = 0;        // 9 + 1 = 10 -> write 0, carry continues left
        }
        // If we get here, every digit was 9 (e.g. 999 -> 1000): need an extra slot.
        int[] result = new int[digits.length + 1];
        result[0] = 1;            // leading 1; the rest default to 0
        return result;
    }

    public static void main(String[] args) {
        PlusOne sol = new PlusOne();
        System.out.println("[1,2,3] -> " + java.util.Arrays.toString(sol.plusOne(new int[]{1, 2, 3}))); // [1,2,4]
        System.out.println("[9,9,9] -> " + java.util.Arrays.toString(sol.plusOne(new int[]{9, 9, 9}))); // [1,0,0,0]
        System.out.println("[4,3,2,1] -> " + java.util.Arrays.toString(sol.plusOne(new int[]{4, 3, 2, 1}))); // [4,3,2,2]
    }
}

/* COMPLEXITY: Time O(d), Space O(1) (or O(d) only for the all-9s carry-out case).
   TIPS/GOTCHAS: Early-return on the first digit < 9. Only an all-9s input needs a longer output array. */
