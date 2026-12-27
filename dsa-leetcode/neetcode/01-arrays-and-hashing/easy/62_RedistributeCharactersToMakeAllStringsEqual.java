/*
Problem 62: Redistribute Characters to Make All Strings Equal  [Arrays & Hashing | Easy]
LeetCode: 1897 - https://leetcode.com/problems/redistribute-characters-to-make-all-strings-equal/

--- PROBLEM STATEMENT ---
You are given an array of strings `words` (1-indexed conceptually). In one operation you may
pick any two indices i and j and move ANY character from words[i] to ANY position in words[j].
Return true if you can make every string in `words` equal using any number of operations,
otherwise false.

Constraints:
- 1 <= words.length <= 100
- 1 <= words[i].length <= 100
- words[i] consists of lowercase English letters.

Example:
  Input:  words = ["abc","aabc","bc"]
  Output: true
  Explanation: Move a 'b' to words[0] and an 'a' to words[2]; every word becomes "abc".
  Input:  words = ["ab","a"] -> false

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Since characters can be moved freely between any words, position doesn't matter — only the
total multiset of letters does. A naive idea is to try simulating redistributions, but that
is wasteful. The real observation: to split letters evenly into k equal words, each letter's
total count must be divisible by k (the number of words). There is no faster "brute force"
worth coding; the counting insight is the natural solution.

--- OPTIMAL (how I'd explain it in an interview) ---
Pool all characters across all words into a frequency table of the 26 lowercase letters.
Because letters can be placed anywhere in any word, the words can be made equal if and only
if every letter's total frequency is divisible by the number of words k (so it can be split
evenly, giving each word freq/k copies). Build the 26-count array in one pass, then verify
each count % k == 0. O(total chars) time, O(1) space (fixed 26-size array).
*/

class RedistributeCharactersToMakeAllStringsEqual {

    static boolean makeEqual(String[] words) {
        int[] freq = new int[26];          // total count of each lowercase letter across all words
        for (String w : words)
            for (int i = 0; i < w.length(); i++)
                freq[w.charAt(i) - 'a']++;  // tally every character into the pool

        int k = words.length;              // number of words we must split the pool into evenly
        // Each letter must divide evenly among the k words, else they can't all be equal.
        for (int c : freq) if (c % k != 0) return false;
        return true;
    }

    public static void main(String[] args) {
        System.out.println(makeEqual(new String[]{"abc", "aabc", "bc"})); // true
        System.out.println(makeEqual(new String[]{"ab", "a"}));           // false
    }
}

/* COMPLEXITY: Time O(N) where N = total characters, Space O(1) (fixed 26).  TIPS/GOTCHAS:
   Position is irrelevant — only counts matter; the test is "every letter count divisible by #words". */
