/*
Problem 02: Greatest Common Divisor of Strings  [Math & Geometry | Easy]
LeetCode: 1071 - https://leetcode.com/problems/greatest-common-divisor-of-strings/

--- PROBLEM STATEMENT ---
For two strings s and t, we say "t divides s" if s can be formed by concatenating t with
itself one or more times (s = t + t + ... + t). Given strings str1 and str2, return the
largest string x such that x divides both str1 and str2.
Constraints: 1 <= str1.length, str2.length <= 1000; both consist of English uppercase letters.

Example:
  Input:  str1 = "ABCABC", str2 = "ABC"
  Output: "ABC"

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The candidate divisor length must divide both string lengths. So I could try every prefix
length L from min(len1, len2) down to 1, where L divides both lengths, take that prefix as
a candidate, and verify it actually tiles both strings by repeated concatenation. The first
(largest) one that works is the answer. Checking each candidate costs O(n) and there can be
O(n) divisor lengths, giving O(n^2).

--- OPTIMAL (how I'd explain it in an interview) ---
Key insight: a common divisor string exists if and only if str1 + str2 == str2 + str1 (the
two strings share the same repeating unit). If that holds, the answer's length is gcd of the
two lengths, because the repeating unit's length must divide both. So I check the concatenation
equality, and if true return the prefix of str1 with length gcd(len1, len2). This is O(n) plus
O(log) for the numeric gcd.
*/

class GreatestCommonDivisorOfStrings {

    static String gcdOfStrings(String str1, String str2) {
        // If they don't share a common base unit, the two orders won't match.
        if (!(str1 + str2).equals(str2 + str1)) return "";
        // The repeating unit length is gcd of the two lengths.
        int g = gcd(str1.length(), str2.length());
        return str1.substring(0, g);
    }

    // Standard Euclidean algorithm on integers.
    static int gcd(int a, int b) {
        return b == 0 ? a : gcd(b, a % b);
    }

    public static void main(String[] args) {
        System.out.println(gcdOfStrings("ABCABC", "ABC"));     // ABC
        System.out.println(gcdOfStrings("ABABAB", "ABAB"));    // AB
        System.out.println(gcdOfStrings("LEET", "CODE"));      // (empty)
    }
}

/* COMPLEXITY: Time O(n + m) for the concat compare, Space O(n + m) for the concatenations.
   TIPS/GOTCHAS: The str1+str2 == str2+str1 trick is the elegant part. The answer length is
   gcd of lengths, NOT min length. Return "" when no common divisor. */
