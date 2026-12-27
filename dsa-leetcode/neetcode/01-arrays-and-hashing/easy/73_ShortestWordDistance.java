/*
Problem 73: Shortest Word Distance  [Arrays & Hashing | Easy]
LeetCode: 243 - https://leetcode.com/problems/shortest-word-distance/
LOCKED (LeetCode Premium): statement reconstructed from public sources.

--- PROBLEM STATEMENT ---
Given an array of strings wordsDict and two different strings word1 and word2,
return the shortest distance between these two words in the list. Distance is the
absolute difference of their indices. You may assume word1 != word2 and both
words exist in the list.

Constraints:
- 2 <= wordsDict.length <= 3 * 10^4
- 1 <= wordsDict[i].length <= 10
- word1 and word2 are both in wordsDict, and word1 != word2.

Example:
Input:  wordsDict = ["practice","makes","perfect","coding","makes"], word1 = "coding", word2 = "practice"
Output: 3   (indices 3 and 0 -> |3-0| = 3)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The naive idea is to find every index where word1 appears and every index where
word2 appears, then compare each pair of indices and take the minimum absolute
difference. That means two nested loops over the matching positions. In the worst
case (both words appear many times) this is O(n^2) time and O(n) extra space to
store the index lists. It works but does a lot of redundant comparisons.

--- OPTIMAL (how I'd explain it in an interview) ---
The key insight: we only ever need the MOST RECENT index of each word as we scan
left to right, because moving forward only increases distance to older positions.
Keep two pointers i1 and i2 for the last seen index of word1 and word2. On each
match, update that pointer, and if both have been seen, update the running minimum
with |i1 - i2|. One pass, O(n) time, O(1) space.
*/

class ShortestWordDistance {

    static int shortestDistance(String[] wordsDict, String word1, String word2) {
        int i1 = -1, i2 = -1;                 // last seen indices of word1 and word2
        int min = Integer.MAX_VALUE;          // running shortest distance
        for (int i = 0; i < wordsDict.length; i++) {
            if (wordsDict[i].equals(word1)) {
                i1 = i;                       // remember latest position of word1
            } else if (wordsDict[i].equals(word2)) {
                i2 = i;                       // remember latest position of word2
            }
            // only compute distance once both words have been seen at least once
            if (i1 != -1 && i2 != -1) {
                min = Math.min(min, Math.abs(i1 - i2));
            }
        }
        return min;
    }

    public static void main(String[] args) {
        String[] words = {"practice", "makes", "perfect", "coding", "makes"};
        System.out.println(shortestDistance(words, "coding", "practice")); // 3
        System.out.println(shortestDistance(words, "makes", "coding"));    // 1
    }
}

/* COMPLEXITY: Time O(n), Space O(1).  TIPS/GOTCHAS: Use else-if so a single scan
   handles both words; never reset pointers. word1 != word2 is guaranteed. */
