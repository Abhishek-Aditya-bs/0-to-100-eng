/*
Problem 19: Sentence Similarity III  [Two Pointers | Medium]
LeetCode: 1813 - https://leetcode.com/problems/sentence-similarity-iii/

--- PROBLEM STATEMENT ---
A sentence is a list of words separated by single spaces with no leading or trailing spaces.
Two sentences s1 and s2 are SIMILAR if it is possible to INSERT an arbitrary sentence (possibly
empty) inside ONE of these sentences such that the two sentences become equal. For example,
s1 = "Hello Jane" and s2 = "Hello my name is Jane" are similar because we can insert
"my name is" between "Hello" and "Jane" in s1. Note: the inserted sentence must be inserted as a
contiguous block of whole words (you cannot split a word). Given two sentences s1 and s2, return
true if they are similar, otherwise return false.

Key constraints:
  - 1 <= s1.length, s2.length <= 100
  - s1 and s2 consist of lowercase/uppercase English letters and spaces.
  - Words are separated by a single space; no leading/trailing spaces.

Example:
  Input:  s1 = "My name is Haley", s2 = "My Haley"
  Output: true
  Explanation: Insert "name is" into s2 between "My" and "Haley" to get s1.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The naive idea is to try EVERY position and EVERY length of an inserted block in the shorter
sentence and check whether it produces the longer one. With up to 100 words there are O(n^2)
insertion windows and each comparison costs O(n), giving roughly O(n^3) work building/comparing
word lists. Since insertion happens as one contiguous chunk, we only ever need to match a common
PREFIX and a common SUFFIX, which is far cheaper.

--- OPTIMAL (how I'd explain it in an interview) ---
Key insight: if we can turn the shorter sentence into the longer by inserting ONE contiguous
block, then the longer sentence must share a common word PREFIX and a common word SUFFIX with the
shorter one, and the inserted block is exactly the middle gap. So split both into word arrays and
use two pointers: advance a front pointer while leading words match, advance a back pointer while
trailing words match. They are similar iff the matched prefix length plus matched suffix length
covers ALL words of the SHORTER sentence (front + back >= min(len1, len2)). O(n) time.
*/

class SentenceSimilarityIII {

    public boolean areSentencesSimilar(String s1, String s2) {
        String[] w1 = s1.split(" ");
        String[] w2 = s2.split(" ");
        int n1 = w1.length, n2 = w2.length;

        int front = 0;                             // count of matching leading words
        // match from the front until words differ or we exhaust the shorter array
        while (front < n1 && front < n2 && w1[front].equals(w2[front])) {
            front++;
        }

        int back = 0;                              // count of matching trailing words
        // match from the back; do not double-count words already used by the prefix
        while (back < n1 - front && back < n2 - front
                && w1[n1 - 1 - back].equals(w2[n2 - 1 - back])) {
            back++;
        }

        // similar iff every word of the SHORTER sentence is covered by prefix+suffix match
        return front + back >= Math.min(n1, n2);
    }

    public static void main(String[] args) {
        SentenceSimilarityIII sol = new SentenceSimilarityIII();

        System.out.println(sol.areSentencesSimilar("My name is Haley", "My Haley")); // true
        System.out.println(sol.areSentencesSimilar("of", "A lot of words"));         // false
        System.out.println(sol.areSentencesSimilar("Eating right now", "Eating"));   // true
    }
}

/* COMPLEXITY: Time O(n) over the words (split is O(total chars)), Space O(n) for the word arrays.
   TIPS/GOTCHAS: Cap the suffix loop with (n - front) on BOTH sides so prefix and suffix don't
   overlap-count the same word. The "insert into one of them" condition reduces to prefix+suffix
   covering the shorter sentence. */
