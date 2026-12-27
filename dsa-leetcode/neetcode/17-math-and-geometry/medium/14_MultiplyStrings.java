/*
Problem 14: Multiply Strings  [Math & Geometry | Medium]
LeetCode: 43 - https://leetcode.com/problems/multiply-strings/

--- PROBLEM STATEMENT ---
Given two non-negative integers num1 and num2 represented as strings, return the
product of num1 and num2, also as a string. You must NOT use any built-in BigInteger
library or convert the inputs to integers directly.
Constraints: 1 <= num1.length, num2.length <= 200; both contain only digits;
neither has leading zeros except the number "0" itself.
Example: Input num1 = "123", num2 = "456"  ->  Output "56088"

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Simulate grade-school long multiplication: for each digit of num2 (right to left),
multiply it by the entire num1 to form a shifted partial product string, then add all
those partial product strings together with string addition. This works but managing
many intermediate strings and repeated string addition is clumsy and costs extra
allocation; time is O(m*n + additions) and space grows with the number of partials.

--- OPTIMAL (how I'd explain it in an interview) ---
Use a single result integer array of length m+n. The crucial observation is that
num1[i] * num2[j] contributes to result positions i+j (carry) and i+j+1 (units). I
multiply every pair of digits, add the product to position i+j+1 plus any existing
value, push the carry up to position i+j, and store the remaining units digit. After
filling the array I convert it to a string, skipping a single leading zero. This is
O(m*n) time and O(m+n) space with no string addition at all.
*/

class MultiplyStrings {
    public String multiply(String num1, String num2) {
        if (num1.equals("0") || num2.equals("0")) {
            return "0";                       // short-circuit zero product
        }
        int m = num1.length(), n = num2.length();
        int[] res = new int[m + n];           // max digits of product = m + n

        // Multiply each digit pair, placing contributions at i+j and i+j+1.
        for (int i = m - 1; i >= 0; i--) {
            int d1 = num1.charAt(i) - '0';
            for (int j = n - 1; j >= 0; j--) {
                int d2 = num2.charAt(j) - '0';
                int sum = d1 * d2 + res[i + j + 1];  // add into the "units" slot
                res[i + j + 1] = sum % 10;           // keep units digit
                res[i + j] += sum / 10;              // carry up to the next slot
            }
        }

        // Build the string, skipping at most one leading zero.
        StringBuilder sb = new StringBuilder();
        for (int k = 0; k < res.length; k++) {
            if (sb.length() == 0 && res[k] == 0) continue; // skip leading zeros
            sb.append(res[k]);
        }
        return sb.toString();
    }

    public static void main(String[] args) {
        MultiplyStrings s = new MultiplyStrings();
        System.out.println(s.multiply("123", "456"));  // expect 56088
        System.out.println(s.multiply("2", "3"));      // expect 6
    }
}

/* COMPLEXITY: Time O(m*n), Space O(m+n).
   TIPS/GOTCHAS: Product of digit i and j lands at indices i+j (carry) and i+j+1 (units);
   handle the "0" input early and strip a single leading zero at the end. */
