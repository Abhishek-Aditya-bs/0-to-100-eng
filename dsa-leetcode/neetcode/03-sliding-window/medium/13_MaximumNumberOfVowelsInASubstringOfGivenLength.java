/*
Problem 13: Maximum Number of Vowels in a Substring of Given Length  [Sliding Window | Medium]
LeetCode: 1456 - https://leetcode.com/problems/maximum-number-of-vowels-in-a-substring-of-given-length/

--- PROBLEM STATEMENT ---
Given a string s and an integer k, return the maximum number of vowel letters in any
substring of s with length k. Vowel letters are 'a', 'e', 'i', 'o', and 'u'.

Constraints: 1 <= s.length <= 1e5; s consists of lowercase English letters; 1 <= k <= s.length.

Example:
  Input:  s = "abciiidef", k = 3
  Output: 3
  Explanation: The substring "iii" contains 3 vowels.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Consider every substring of length k (there are n-k+1 of them), and for each, scan all k
characters counting vowels, tracking the maximum. That is O(n*k) time, O(1) space. With
n and k both up to 1e5 this can approach 1e10 operations, far too slow.

--- OPTIMAL (how I'd explain it in an interview) ---
Use a fixed-size sliding window of width k. First count vowels in the initial window
[0..k-1]. Then slide one step at a time: when the window moves right, add 1 if the new
right character is a vowel and subtract 1 if the character that just left (at index i-k)
was a vowel. Keep the running max. This visits each character a constant number of times,
giving O(n) time and O(1) space. Early exit once the count equals k (the max possible).
*/

class MaximumNumberOfVowelsInASubstringOfGivenLength {

    public int maxVowels(String s, int k) {
        int count = 0;
        // count vowels in the first window [0, k-1]
        for (int i = 0; i < k; i++) {
            if (isVowel(s.charAt(i))) count++;
        }
        int best = count;
        // slide the window one char at a time
        for (int i = k; i < s.length(); i++) {
            if (isVowel(s.charAt(i))) count++;        // new char entering on the right
            if (isVowel(s.charAt(i - k))) count--;    // old char leaving on the left
            best = Math.max(best, count);
            if (best == k) return k;                  // can't beat full window of vowels
        }
        return best;
    }

    private boolean isVowel(char c) {
        return c == 'a' || c == 'e' || c == 'i' || c == 'o' || c == 'u';
    }

    public static void main(String[] args) {
        MaximumNumberOfVowelsInASubstringOfGivenLength s =
                new MaximumNumberOfVowelsInASubstringOfGivenLength();
        System.out.println(s.maxVowels("abciiidef", 3)); // 3
        System.out.println(s.maxVowels("aeiou", 2));     // 2
        System.out.println(s.maxVowels("leetcode", 3));  // 2
    }
}

/* COMPLEXITY: Time O(n), Space O(1).
   TIPS/GOTCHAS: It's a FIXED-size window, so add the entering char AND remove the leaving char on each slide. The early return at count==k is a nice optimization. */
