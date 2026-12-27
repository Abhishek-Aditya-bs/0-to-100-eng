/*
Problem 04: Construct K Palindrome Strings  [Greedy | Medium]
LeetCode: 1400 - https://leetcode.com/problems/construct-k-palindrome-strings/

--- PROBLEM STATEMENT ---
Given a string s and an integer k, return true if you can use ALL the characters in s to
construct exactly k NON-EMPTY palindrome strings, or false otherwise.
Constraints: 1 <= s.length <= 10^5, lowercase letters; 1 <= k <= 10^5.
Example:
  Input:  s = "annabelle", k = 2
  Output: true   (e.g. "anna" + "elble")

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
A naive approach tries to actually partition the multiset of characters into k groups and
test whether each group can be arranged into a palindrome. The number of ways to split
characters across k strings is combinatorial / exponential, so explicitly enumerating
partitions is intractable for s up to 10^5. Time is exponential, space is large for storing
candidate groupings.

--- OPTIMAL (how I'd explain it in an interview) ---
A string is a palindrome iff at most one of its characters has an odd frequency. Two boundary
facts settle the answer with just a character-frequency count. (1) If k > s.length we cannot
form k non-empty strings -> false. (2) Each character with an ODD total frequency must sit in
the center of some palindrome, so we need at least oddCount palindromes; if oddCount > k it is
impossible. Otherwise oddCount <= k <= len, and we can always pad the remaining palindromes
(even-frequency leftovers distribute freely), so the answer is true. One O(n) frequency pass.
*/

class ConstructKPalindromeStrings {

    public boolean canConstruct(String s, int k) {
        // Cannot make k non-empty strings if there aren't enough characters.
        if (s.length() < k) return false;

        int[] freq = new int[26];
        for (char c : s.toCharArray()) freq[c - 'a']++;

        // Count characters with odd frequency: each needs its own palindrome center.
        int oddCount = 0;
        for (int f : freq) if ((f & 1) == 1) oddCount++;

        // Feasible exactly when oddCount <= k (we already ensured k <= s.length()).
        return oddCount <= k;
    }

    public static void main(String[] args) {
        ConstructKPalindromeStrings sol = new ConstructKPalindromeStrings();
        System.out.println(sol.canConstruct("annabelle", 2)); // true
        System.out.println(sol.canConstruct("leetcode", 3));  // false
    }
}

/* COMPLEXITY: Time O(n), Space O(1) (26-size array).
   TIPS/GOTCHAS: Two checks only -> k <= len AND oddCount <= k. Even-frequency chars never
   constrain feasibility; only odd-frequency centers and the non-empty count matter. */
