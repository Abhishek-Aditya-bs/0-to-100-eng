/*
Problem 05: Add Binary  [Bit Manipulation | Easy]
LeetCode: 67 - https://leetcode.com/problems/add-binary/

--- PROBLEM STATEMENT ---
Given two binary strings `a` and `b`, return their sum as a binary string.

Constraints:
  - 1 <= a.length, b.length <= 10^4
  - a and b consist only of '0' or '1' characters.
  - Each string does not contain leading zeros except for the zero itself.

Example:
  Input:  a = "11", b = "1"
  Output: "100"

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
A tempting approach is to parse both strings into integers, add them, and
convert back to binary (Integer.parseInt(a,2)). This fails because the strings
can be up to 10^4 bits long - far beyond what int or even long can hold. So the
"easy" numeric conversion does not work at scale.

--- OPTIMAL (how I'd explain it in an interview) ---
Do schoolbook binary addition from right to left, tracking a carry. Walk both
strings with two pointers from their ends; at each step add the two bits (0 if a
pointer has run off) plus the carry, append (sum & 1) to the result, and set
carry = sum >> 1. After the loop, if carry remains, append it. Reverse the
collected digits at the end. O(max(len) ) time, no overflow.
*/

class AddBinary {
    static String addBinary(String a, String b) {
        StringBuilder sb = new StringBuilder();
        int i = a.length() - 1, j = b.length() - 1, carry = 0;
        while (i >= 0 || j >= 0 || carry != 0) {
            int sum = carry;                         // start with carry-in
            if (i >= 0) sum += a.charAt(i--) - '0';  // add bit from a if present
            if (j >= 0) sum += b.charAt(j--) - '0';  // add bit from b if present
            sb.append(sum & 1);                      // current result bit
            carry = sum >> 1;                        // carry to next column
        }
        return sb.reverse().toString();              // built right-to-left
    }

    public static void main(String[] args) {
        System.out.println(addBinary("11", "1"));       // 100
        System.out.println(addBinary("1010", "1011"));  // 10101
    }
}

/* COMPLEXITY: Time O(max(|a|,|b|)), Space O(max(|a|,|b|)) for the result.
   TIPS/GOTCHAS: Don't parse to int/long (overflows for long strings); handle a
   final leftover carry, and remember to reverse since you build LSB-first. */
