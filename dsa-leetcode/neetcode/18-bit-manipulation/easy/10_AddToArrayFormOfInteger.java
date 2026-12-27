/*
Problem 10: Add to Array-Form of Integer  [Bit Manipulation | Easy]
LeetCode: 989 - https://leetcode.com/problems/add-to-array-form-of-integer/

--- PROBLEM STATEMENT ---
The array-form of an integer `num` is an array representing its digits in left
to right order. Given num (the array-form of an integer) and an integer k,
return the array-form of the integer num + k.

Constraints:
  - 1 <= num.length <= 10^4
  - 0 <= num[i] <= 9
  - num does not contain leading zeros except for the value 0 itself.
  - 1 <= k <= 10^4

Example:
  Input:  num = [1,2,0,0], k = 34
  Output: [1,2,3,4]
  Explanation: 1200 + 34 = 1234.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
You might try to convert the digit array into a single integer, add k, and split
back into digits. This breaks because num can be up to 10^4 digits long, vastly
exceeding int/long capacity. (BigInteger would work but is overkill and not the
intended technique.)

--- OPTIMAL (how I'd explain it in an interview) ---
Treat k itself as the running carry and add digit-by-digit from the least
significant end. Walk num from the last index to the first: add the current
digit to k, record (total % 10) as the new digit, and set k = total / 10 (the
carry). Continue while there are digits or k is still nonzero, prepending each
produced digit. This naturally handles k spilling into new leading digits.
O(max(len, log k)) time.
*/

import java.util.ArrayList;
import java.util.LinkedList;
import java.util.List;

class AddToArrayFormOfInteger {
    static List<Integer> addToArrayForm(int[] num, int k) {
        LinkedList<Integer> result = new LinkedList<>(); // addFirst gives O(1) prepend
        int i = num.length - 1;
        while (i >= 0 || k > 0) {
            int sum = k;                       // remaining k acts as carry
            if (i >= 0) sum += num[i--];       // add the next digit if available
            result.addFirst(sum % 10);         // least significant digit of sum
            k = sum / 10;                      // carry over to the next column
        }
        return new ArrayList<>(result);
    }

    public static void main(String[] args) {
        System.out.println(addToArrayForm(new int[]{1,2,0,0}, 34)); // [1,2,3,4]
        System.out.println(addToArrayForm(new int[]{2,7,4}, 181));  // [4,5,5]
        System.out.println(addToArrayForm(new int[]{9,9,9}, 1));    // [1,0,0,0]
    }
}

/* COMPLEXITY: Time O(max(n, log10 k)), Space O(n) for the output list.
   TIPS/GOTCHAS: Fold k directly into the carry instead of converting to a number
   (the digit array can exceed long range); keep looping while k > 0 to flush any
   extra leading digits like the 999+1 -> 1000 case. */
