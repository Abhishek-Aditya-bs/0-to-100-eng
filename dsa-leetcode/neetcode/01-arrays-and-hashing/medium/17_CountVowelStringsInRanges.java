/*
Problem 17: Count Vowel Strings in Ranges  [Arrays & Hashing | Medium]
LeetCode: 2559 - https://leetcode.com/problems/count-vowel-strings-in-ranges/

--- PROBLEM STATEMENT ---
You are given a 0-indexed array of strings words and a 2D array of integers queries.
Each query queries[i] = [li, ri] asks for the number of strings at indices li..ri (inclusive)
that BOTH start and end with a vowel ('a','e','i','o','u').
Return an array ans where ans[i] is the answer to the i-th query.

Constraints:
  1 <= words.length <= 10^5,  1 <= words[i].length <= 40
  words[i] and queries consist of lowercase letters / valid indices
  1 <= queries.length <= 10^5,  0 <= li <= ri < words.length

Example:
  Input:  words = ["aba","bcb","ece","aa","e"], queries = [[0,2],[1,4],[1,1]]
  Output: [2,3,0]
  Vowel strings are "aba","ece","aa","e". Query [0,2] -> "aba","ece" = 2;
  [1,4] -> "ece","aa","e" = 3; [1,1] -> "bcb" only = 0.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The naive approach answers each query independently: for query [l,r], loop from l to r and count how
many words start and end with a vowel. With up to 10^5 queries each scanning up to 10^5 words, this is
O(Q * n) in the worst case, which is far too slow.

--- OPTIMAL (how I'd explain it in an interview) ---
Each word's "is a vowel string" status is fixed, so precompute it once and use a prefix-sum array.
Build prefix[i+1] = prefix[i] + (1 if words[i] is a vowel string else 0). Then any range count is
prefix[r+1] - prefix[l] in O(1). Checking a word is O(1): just inspect its first and last characters.
Total time is O(n + Q), space O(n) for the prefix array.
*/

import java.util.*;

class CountVowelStringsInRanges {

    int[] vowelStrings(String[] words, int[][] queries) {
        int n = words.length;
        int[] prefix = new int[n + 1]; // prefix[i] = count of vowel strings in words[0..i-1]
        for (int i = 0; i < n; i++) {
            prefix[i + 1] = prefix[i] + (isVowelString(words[i]) ? 1 : 0);
        }
        int[] ans = new int[queries.length];
        for (int i = 0; i < queries.length; i++) {
            int l = queries[i][0], r = queries[i][1];
            // Range [l, r] count via prefix difference, O(1).
            ans[i] = prefix[r + 1] - prefix[l];
        }
        return ans;
    }

    // A word qualifies if its first and last chars are both vowels.
    private boolean isVowelString(String w) {
        return isVowel(w.charAt(0)) && isVowel(w.charAt(w.length() - 1));
    }

    private boolean isVowel(char c) {
        return c == 'a' || c == 'e' || c == 'i' || c == 'o' || c == 'u';
    }

    public static void main(String[] args) {
        CountVowelStringsInRanges s = new CountVowelStringsInRanges();
        System.out.println(Arrays.toString(s.vowelStrings(
                new String[]{"aba", "bcb", "ece", "aa", "e"},
                new int[][]{{0, 2}, {1, 4}, {1, 1}}))); // [2, 3, 0]
        System.out.println(Arrays.toString(s.vowelStrings(
                new String[]{"a", "e", "i"},
                new int[][]{{0, 2}, {0, 1}, {2, 2}}))); // [3, 2, 1]
    }
}

/* COMPLEXITY: Time O(n + Q), Space O(n) for the prefix array. TIPS/GOTCHAS: classic prefix-sum-of-a-
   boolean pattern; size the prefix array n+1 and use prefix[r+1]-prefix[l] to avoid off-by-one. */
