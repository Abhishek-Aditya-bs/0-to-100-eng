/*
Problem 77: Shortest Word Distance II  [Arrays & Hashing | Medium]
LeetCode: 244 - https://leetcode.com/problems/shortest-word-distance-ii/
LOCKED (LeetCode Premium): statement reconstructed from public sources.

--- PROBLEM STATEMENT ---
Design a data structure that, given an array of strings wordsDict, will be initialized once and then
answer many shortest-distance queries. Implement WordDistance:
  - WordDistance(String[] wordsDict): initializes with the array of words.
  - int shortest(String word1, String word2): returns the minimum index distance |i - j| between
    any occurrence of word1 and any occurrence of word2. word1 != word2 and both exist in wordsDict.

Constraints:
  1 <= wordsDict.length <= 3*10^4,  word1 and word2 both occur, word1 != word2,
  up to 5000 calls to shortest.

Example:
  Input:  wordsDict = ["practice","makes","perfect","coding","makes"]
          shortest("coding","practice") -> 3 ; shortest("makes","coding") -> 1
  Output: 3, then 1

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
A naive shortest() scans the whole array each call, recording the most recent index of word1 and
word2 and tracking the minimum gap. That is O(n) per query. With up to 5000 queries on a 3*10^4 array
this repeats the full scan thousands of times, ignoring that the array never changes between queries.

--- OPTIMAL (how I'd explain it in an interview) ---
Precompute once: a HashMap from each word to the sorted list of indices where it occurs (insertion
order is already sorted). For a query, merge the two index lists with two pointers, always advancing
the pointer at the smaller index, and track the minimum absolute difference. Each query is then
O(len(list1) + len(list2)) instead of O(n), and the construction cost is paid only once.
*/

import java.util.*;

class ShortestWordDistanceII {

    static class WordDistance {
        // word -> ascending list of indices where it appears
        private final Map<String, List<Integer>> positions = new HashMap<>();

        WordDistance(String[] wordsDict) {
            for (int i = 0; i < wordsDict.length; i++) {
                positions.computeIfAbsent(wordsDict[i], k -> new ArrayList<>()).add(i);
            }
        }

        int shortest(String word1, String word2) {
            List<Integer> a = positions.get(word1);
            List<Integer> b = positions.get(word2);
            int i = 0, j = 0, best = Integer.MAX_VALUE;
            // Two-pointer merge over two sorted index lists.
            while (i < a.size() && j < b.size()) {
                int ai = a.get(i), bj = b.get(j);
                best = Math.min(best, Math.abs(ai - bj)); // candidate gap
                if (ai < bj) i++;  // advance the smaller index to shrink the gap
                else j++;
            }
            return best;
        }
    }

    public static void main(String[] args) {
        WordDistance wd = new WordDistance(
                new String[]{"practice", "makes", "perfect", "coding", "makes"});
        System.out.println(wd.shortest("coding", "practice")); // 3
        System.out.println(wd.shortest("makes", "coding"));     // 1
    }
}

/* COMPLEXITY: Build O(n); shortest O(|list1|+|list2|).  Space O(n).  TIPS/GOTCHAS: Index lists are
   already ascending (built left-to-right), so a two-pointer merge needs no sorting. */
