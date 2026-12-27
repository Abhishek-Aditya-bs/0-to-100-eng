/*
Problem 42: Maximum Product of The Length of Two Palindromic Subsequences  [Arrays & Hashing | Medium]
LeetCode: 2002 - https://leetcode.com/problems/maximum-product-of-the-length-of-two-palindromic-subsequences/

--- PROBLEM STATEMENT ---
Given a string s, find two DISJOINT palindromic subsequences of s such that the product of their
lengths is maximized. Two subsequences are disjoint if they do not share any index of s (an index
may be used by at most one of them). Return the maximum possible product of the two lengths.
A subsequence keeps relative order after deleting zero or more characters; a palindrome reads the
same forwards and backwards.
Constraints: 1 <= s.length <= 12; s consists of lowercase English letters.
Example: Input s = "leetcodecom"  Output 9
  Choose "ete" (len 3) and "cdc" (len 3) using disjoint indices; product = 3 * 3 = 9.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Try every way to split the indices of s into two groups and check whether each group forms a
palindromic subsequence, tracking the max product of their lengths. Naively assigning each of n
characters to "first set", "second set", or "unused" is 3^n combinations, and for each you verify
two palindromes. Because n <= 12 this is small, but framed this way it is exponential and clumsy.

--- OPTIMAL (how I'd explain it in an interview) ---
The tiny bound (n <= 12) screams bitmask enumeration. Each subset of indices is a bitmask in
[0, 2^n). First precompute, for every mask, whether the characters it selects (in index order)
form a palindrome and what its length (popcount) is. Then enumerate every palindromic mask m1 and
iterate only over masks m2 that are also palindromic AND disjoint from m1 (m1 & m2 == 0), taking
max(len(m1) * len(m2)). Storing only valid palindromic masks keeps the pair loop fast.

*/

import java.util.ArrayList;
import java.util.List;

class MaximumProductOfTheLengthOfTwoPalindromicSubsequences {

    public int maxProduct(String s) {
        int n = s.length();
        int total = 1 << n;

        // palindromeLen[mask] = length of subsequence if it is a palindrome, else 0
        int[] palindromeLen = new int[total];
        List<Integer> validMasks = new ArrayList<>(); // masks that are non-empty palindromes

        for (int mask = 1; mask < total; mask++) {
            if (isPalindrome(s, mask, n)) {
                palindromeLen[mask] = Integer.bitCount(mask); // length = number of chosen indices
                validMasks.add(mask);
            }
        }

        int best = 0;
        // Pair up two palindromic masks that use no common index (disjoint)
        for (int i = 0; i < validMasks.size(); i++) {
            int m1 = validMasks.get(i);
            for (int j = i + 1; j < validMasks.size(); j++) {
                int m2 = validMasks.get(j);
                if ((m1 & m2) == 0) { // disjoint: no shared character index
                    best = Math.max(best, palindromeLen[m1] * palindromeLen[m2]);
                }
            }
        }
        return best;
    }

    // Check whether the characters selected by 'mask' (in increasing index order) form a palindrome
    private boolean isPalindrome(String s, int mask, int n) {
        int lo = 0, hi = n - 1;
        while (lo < hi) {
            // advance lo to the next selected index
            while (lo < hi && (mask & (1 << lo)) == 0) lo++;
            // retreat hi to the previous selected index
            while (lo < hi && (mask & (1 << hi)) == 0) hi--;
            if (lo < hi) {
                if (s.charAt(lo) != s.charAt(hi)) return false;
                lo++;
                hi--;
            }
        }
        return true;
    }

    public static void main(String[] args) {
        MaximumProductOfTheLengthOfTwoPalindromicSubsequences sol =
                new MaximumProductOfTheLengthOfTwoPalindromicSubsequences();

        System.out.println(sol.maxProduct("leetcodecom"));  // 9
        System.out.println(sol.maxProduct("accbcaxxcxx"));   // 25
        System.out.println(sol.maxProduct("bb"));            // 1
    }
}

/* COMPLEXITY: Time O(2^n * n) to classify masks plus O(P^2) to pair valid masks (P = number of
   palindromic masks); Space O(2^n).  TIPS/GOTCHAS: Only n <= 12 makes 2^n feasible; keep only
   palindromic masks for the pair loop and use bitCount for length and (m1 & m2)==0 for disjointness. */
