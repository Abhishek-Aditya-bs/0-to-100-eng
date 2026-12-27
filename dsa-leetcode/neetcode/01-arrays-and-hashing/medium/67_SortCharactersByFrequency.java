/*
Problem 67: Sort Characters By Frequency  [Arrays & Hashing | Medium]
LeetCode: 451 - https://leetcode.com/problems/sort-characters-by-frequency/

--- PROBLEM STATEMENT ---
Given a string s, sort it in DECREASING order based on the frequency of the characters. The
frequency of a character is the number of times it appears. Return the sorted string. Multiple
valid answers exist if characters tie on frequency.
Constraints: 1 <= s.length <= 5*10^5; s consists of uppercase/lowercase English letters and digits.

Worked example:
    Input:  s = "tree"
    Output: "eert"  ('e' appears twice, 't' and 'r' once; "eetr" is also accepted)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Count each character's frequency in a map, then repeatedly scan the map to find the current
maximum-frequency character, append it that many times, and remove it; repeat until the map is
empty. Repeatedly scanning for the max is O(k^2) over the distinct-character set, and it is
clumsier than just sorting the distinct characters once.

--- OPTIMAL (how I'd explain it in an interview) ---
Count frequencies in a map (or int[128] array). Then sort the distinct characters by frequency
descending. Finally build the answer by appending each character repeated by its count. Because
the alphabet is tiny (letters + digits), an even faster alternative is BUCKET SORT: bucket index
= frequency, then read buckets from highest to lowest. Both are O(n) dominated.
*/

import java.util.HashMap;
import java.util.Map;

class SortCharactersByFrequency {

    public String frequencySort(String s) {
        // count frequency of every character
        Map<Character, Integer> freq = new HashMap<>();
        for (char c : s.toCharArray()) freq.merge(c, 1, Integer::sum);

        // bucket[f] holds all characters that occur exactly f times
        int maxFreq = 0;
        for (int f : freq.values()) maxFreq = Math.max(maxFreq, f);
        StringBuilder[] buckets = new StringBuilder[maxFreq + 1];
        for (int i = 0; i <= maxFreq; i++) buckets[i] = new StringBuilder();

        for (Map.Entry<Character, Integer> e : freq.entrySet()) {
            char c = e.getKey();
            int f = e.getValue();
            // place the character repeated f times into its frequency bucket
            for (int i = 0; i < f; i++) buckets[f].append(c);
        }

        // read buckets from highest frequency to lowest -> decreasing order
        StringBuilder result = new StringBuilder(s.length());
        for (int f = maxFreq; f >= 1; f--) result.append(buckets[f]);
        return result.toString();
    }

    public static void main(String[] args) {
        SortCharactersByFrequency s = new SortCharactersByFrequency();
        System.out.println(s.frequencySort("tree"));    // eert (or eetr)
        System.out.println(s.frequencySort("Aabb"));    // bbAa (or bbaA)
    }
}

/* COMPLEXITY: Time O(n), Space O(n) for buckets/output (bucket sort avoids the log factor).
   TIPS/GOTCHAS: Characters are case-sensitive ('A' != 'a'). Bucket index by frequency then read
   high-to-low; ties may appear in any order, which the problem allows. */
