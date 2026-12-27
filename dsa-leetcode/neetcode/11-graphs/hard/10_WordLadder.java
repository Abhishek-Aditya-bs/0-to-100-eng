/*
Problem 10: Word Ladder  [Graphs | Hard]
LeetCode: 127 - https://leetcode.com/problems/word-ladder/

--- PROBLEM STATEMENT ---
A transformation sequence from beginWord to endWord using a wordList is a sequence
beginWord -> s1 -> s2 -> ... -> endWord such that every adjacent pair differs by
exactly one letter and every si (for i >= 1) is in wordList (beginWord need not be
in wordList). Return the number of words in the SHORTEST such sequence, or 0 if no
sequence exists. The count includes both endpoints.

Constraints: 1 <= beginWord.length <= 10; endWord.length == beginWord.length;
1 <= wordList.length <= 5000; all words same length, lowercase; all distinct;
beginWord != endWord.

Example:
  Input:  beginWord = "hit", endWord = "cog",
          wordList = ["hot","dot","dog","lot","log","cog"]
  Output: 5
  hit -> hot -> dot -> dog -> cog has 5 words.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Treat each word as a node and connect two words with an edge if they differ by one
letter, building the graph by comparing every pair of words: O(N^2 * L) where N is
the list size and L the word length. Then BFS for the shortest path. The pairwise
edge construction dominates and is wasteful, and DFS would not yield the shortest
ladder. Space is O(N^2) for an explicit edge set in the worst case.

--- OPTIMAL (how I'd explain it in an interview) ---
BFS over implicit edges using wildcard patterns. Preprocess every word into L
generic patterns by replacing each position with '*', and bucket words under each
pattern; words sharing a pattern differ by exactly one letter, giving neighbors in
O(L) per word without pairwise comparison. BFS layer by layer from beginWord,
counting levels; the first time endWord is dequeued the level count is the answer.
Use a visited set to avoid cycles. This is O(N * L * 26)-ish, dominated by pattern
generation and lookups.
*/

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.Set;

class WordLadder {
    public int ladderLength(String beginWord, String endWord, List<String> wordList) {
        Set<String> words = new HashSet<>(wordList);
        if (!words.contains(endWord)) return 0; // endWord must be reachable / in list

        int L = beginWord.length();
        // Map each wildcard pattern (e.g. "h*t") to the words matching it.
        Map<String, List<String>> patternToWords = new HashMap<>();
        for (String w : words) {
            for (int i = 0; i < L; i++) {
                String pattern = w.substring(0, i) + "*" + w.substring(i + 1);
                patternToWords.computeIfAbsent(pattern, k -> new ArrayList<>()).add(w);
            }
        }

        Queue<String> queue = new ArrayDeque<>();
        Set<String> visited = new HashSet<>();
        queue.offer(beginWord);
        visited.add(beginWord);
        int level = 1; // beginWord counts as the first word

        while (!queue.isEmpty()) {
            int sz = queue.size();
            for (int i = 0; i < sz; i++) {
                String cur = queue.poll();
                if (cur.equals(endWord)) return level;
                // Generate the L wildcard patterns and visit all matching words.
                for (int j = 0; j < L; j++) {
                    String pattern = cur.substring(0, j) + "*" + cur.substring(j + 1);
                    for (String next : patternToWords.getOrDefault(pattern, new ArrayList<>())) {
                        if (!visited.contains(next)) {
                            visited.add(next);
                            queue.offer(next);
                        }
                    }
                }
            }
            level++; // advance to the next BFS layer
        }
        return 0; // no transformation sequence
    }

    public static void main(String[] args) {
        WordLadder sol = new WordLadder();
        System.out.println(sol.ladderLength("hit", "cog",
            List.of("hot", "dot", "dog", "lot", "log", "cog"))); // 5
        System.out.println(sol.ladderLength("hit", "cog",
            List.of("hot", "dot", "dog", "lot", "log"))); // 0 (cog not in list)
    }
}

/* COMPLEXITY: Time O(N * L^2) for pattern building/lookup (substring of length L),
   Space O(N * L). TIPS/GOTCHAS: Use the '*' wildcard buckets to avoid O(N^2) edge
   building; BFS layer-counting gives the word count including both endpoints;
   return 0 immediately if endWord is not in the list. */
