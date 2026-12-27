/*
Problem 44: Find All Anagrams in a String  [Arrays & Hashing | Medium]
LeetCode: 438 - https://leetcode.com/problems/find-all-anagrams-in-a-string/

--- PROBLEM STATEMENT ---
Given two strings s and p, return an array of all the start indices of p's anagrams in s.
You may return the answer in any order. An anagram is a rearrangement of all the characters of p.
Constraints: 1 <= s.length, p.length <= 3*10^4; s and p consist of lowercase English letters.
Example: Input s = "cbaebabacd", p = "abc"  Output [0, 6]
  "cba" (index 0) and "bac" (index 6) are anagrams of "abc".

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Slide a window of length len(p) across s. For each of the ~len(s) starting positions, take that
substring, sort it (or build a fresh frequency count) and compare with a sorted/counted version of
p. Each comparison costs O(len(p)) or O(len(p) log len(p)), so total is O(len(s) * len(p)) which is
too slow when both are ~3*10^4. The repeated full recount of every window is the waste.

--- OPTIMAL (how I'd explain it in an interview) ---
Use a fixed-size sliding window of length len(p) with two 26-length frequency arrays: one for p and
one for the current window. Slide one character at a time, incrementing the entering character's
count and decrementing the leaving character's count, so each step is O(1) instead of recounting.
Whenever the window's frequency array equals p's, record the window's start index. Comparing two
26-element arrays is effectively constant time, giving O(len(s)) overall.
*/

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

class FindAllAnagramsInAString {

    public List<Integer> findAnagrams(String s, String p) {
        List<Integer> result = new ArrayList<>();
        int n = s.length(), m = p.length();
        if (m > n) return result; // p can't fit, no anagrams possible

        int[] need = new int[26];   // target letter frequencies from p
        int[] window = new int[26]; // current window letter frequencies

        // Prime both counts with the first window of size m
        for (int i = 0; i < m; i++) {
            need[p.charAt(i) - 'a']++;
            window[s.charAt(i) - 'a']++;
        }
        if (Arrays.equals(need, window)) result.add(0);

        // Slide the window one position at a time
        for (int i = m; i < n; i++) {
            window[s.charAt(i) - 'a']++;       // add the new right-edge char
            window[s.charAt(i - m) - 'a']--;   // remove the char that fell off the left
            if (Arrays.equals(need, window)) {
                result.add(i - m + 1);          // start index of the current window
            }
        }
        return result;
    }

    public static void main(String[] args) {
        FindAllAnagramsInAString sol = new FindAllAnagramsInAString();

        System.out.println(sol.findAnagrams("cbaebabacd", "abc")); // [0, 6]
        System.out.println(sol.findAnagrams("abab", "ab"));        // [0, 1, 2]
    }
}

/* COMPLEXITY: Time O(n) where n = s.length (each Arrays.equals over 26 entries is O(1)), Space O(1)
   (two fixed 26-length arrays).  TIPS/GOTCHAS: Guard the m > n case up front; slide by add-right /
   drop-left instead of rebuilding the count each step. */
