/*
Problem 16: Group Anagrams  [Arrays & Hashing | Medium]
LeetCode: 49 - https://leetcode.com/problems/group-anagrams/

--- PROBLEM STATEMENT ---
Given an array of strings strs, group the anagrams together. You can return the answer in any order.
An anagram is a word formed by rearranging the letters of another, using all original letters exactly once.

Constraints:
  1 <= strs.length <= 10^4
  0 <= strs[i].length <= 100
  strs[i] consists of lowercase English letters.

Example:
  Input:  strs = ["eat","tea","tan","ate","nat","bat"]
  Output: [["bat"],["nat","tan"],["ate","eat","tea"]]   (any grouping/order is fine)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The naive approach compares every pair of strings to test if they are anagrams (e.g. sort each and
compare, or count letters). You would maintain groups and, for each new string, scan existing groups
checking membership. That pairwise comparison is roughly O(n^2 * k) where k is string length, which
is too slow for 10^4 strings.

--- OPTIMAL (how I'd explain it in an interview) ---
Give each anagram class a canonical key so equal-key strings land in the same bucket via a HashMap.
Two good keys: the sorted characters of the string, or a fixed-size 26-letter frequency signature.
Sorting each string is O(k log k); the frequency-count key is O(k) and avoids the sort, so I'll build
a count-of-each-letter string as the key. Iterate once, append each string to its bucket, then return
the bucket values. Total time O(n*k), space O(n*k).
*/

import java.util.*;

class GroupAnagrams {

    List<List<String>> groupAnagrams(String[] strs) {
        Map<String, List<String>> groups = new HashMap<>();
        for (String s : strs) {
            // Build a 26-length frequency signature as the canonical key.
            int[] count = new int[26];
            for (char ch : s.toCharArray()) count[ch - 'a']++;
            // Encode counts into a delimited string so anagrams share one key.
            StringBuilder key = new StringBuilder();
            for (int c : count) key.append(c).append('#');
            // Bucket the original string under that key.
            groups.computeIfAbsent(key.toString(), k -> new ArrayList<>()).add(s);
        }
        return new ArrayList<>(groups.values());
    }

    public static void main(String[] args) {
        GroupAnagrams g = new GroupAnagrams();
        System.out.println(g.groupAnagrams(new String[]{"eat", "tea", "tan", "ate", "nat", "bat"}));
        // e.g. [[bat], [tan, nat], [eat, tea, ate]]
        System.out.println(g.groupAnagrams(new String[]{""}));  // [[]]
        System.out.println(g.groupAnagrams(new String[]{"a"})); // [[a]]
    }
}

/* COMPLEXITY: Time O(n*k) where n=#strings, k=max length (count key avoids the log factor of sorting);
   Space O(n*k). TIPS/GOTCHAS: use a delimiter ('#') between counts so "1,11" vs "11,1" don't collide;
   handle empty strings (key is all zeros) correctly. */
