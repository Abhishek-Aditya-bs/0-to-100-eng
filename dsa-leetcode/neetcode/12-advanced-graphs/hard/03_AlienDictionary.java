/*
Problem 03: Alien Dictionary  [Advanced Graphs | Hard]
LeetCode: 269 - https://leetcode.com/problems/alien-dictionary/
LOCKED (LeetCode Premium): statement reconstructed from public sources.

--- PROBLEM STATEMENT ---
There is a new alien language that uses the English alphabet, but the order among
letters is unknown. You are given a list of words from this language's dictionary,
where the words are sorted lexicographically by the rules of this new language.
Return a string of the unique letters in the new alien language sorted in the new
lexicographical order. If there is no valid ordering, return "". If there are
multiple valid orderings, return any of them.
Constraints: 1 <= words.length <= 100; 1 <= words[i].length <= 100; lowercase
English letters.
Example:
  Input:  words = ["wrt","wrf","er","ett","rftt"]
  Output: "wertf"

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
You could try to brute-force orderings: generate permutations of the distinct
letters and test each against all adjacent word pairs to see if the list stays
sorted. With up to 26 letters that's 26! permutations - completely infeasible.
Even restricted to letters that appear, it is exponential, so this is purely a
conceptual fallback, not something to actually run.

--- OPTIMAL (how I'd explain it in an interview) ---
Model letters as nodes and derive ordering edges from adjacent word pairs: compare
two consecutive words char by char; the first differing position gives "c1 before
c2", an edge c1 -> c2. Then topologically sort the graph (Kahn's BFS on in-degrees,
or DFS). A cycle means no valid order -> return "". Critical edge case: if a word is
a prefix of the previous longer word (e.g. "abc" then "ab"), the input is invalid ->
return "". Complexity: O(C) where C is total characters across all words.
*/

import java.util.*;

class AlienDictionary {

    public String alienOrder(String[] words) {
        // Build graph only over letters that actually appear.
        Map<Character, Set<Character>> graph = new HashMap<>();
        Map<Character, Integer> inDegree = new HashMap<>();
        for (String w : words) {
            for (char ch : w.toCharArray()) {
                graph.putIfAbsent(ch, new HashSet<>());
                inDegree.putIfAbsent(ch, 0);
            }
        }

        // Derive ordering edges from each adjacent pair of words.
        for (int i = 0; i < words.length - 1; i++) {
            String a = words[i], b = words[i + 1];
            int minLen = Math.min(a.length(), b.length());
            // Invalid: longer word is a prefix of, yet sorted before, the shorter one.
            if (a.length() > b.length() && a.startsWith(b)) return "";
            for (int j = 0; j < minLen; j++) {
                char c1 = a.charAt(j), c2 = b.charAt(j);
                if (c1 != c2) {
                    if (graph.get(c1).add(c2)) {      // add edge once
                        inDegree.put(c2, inDegree.get(c2) + 1);
                    }
                    break; // only the first differing char gives an ordering rule
                }
            }
        }

        // Kahn's topological sort: start from all zero in-degree letters.
        Queue<Character> q = new LinkedList<>();
        for (char c : inDegree.keySet()) if (inDegree.get(c) == 0) q.offer(c);

        StringBuilder sb = new StringBuilder();
        while (!q.isEmpty()) {
            char c = q.poll();
            sb.append(c);
            for (char nxt : graph.get(c)) {
                inDegree.put(nxt, inDegree.get(nxt) - 1);
                if (inDegree.get(nxt) == 0) q.offer(nxt);
            }
        }

        // If we didn't place every letter, a cycle exists -> no valid order.
        return sb.length() == inDegree.size() ? sb.toString() : "";
    }

    public static void main(String[] args) {
        AlienDictionary sol = new AlienDictionary();
        System.out.println(sol.alienOrder(new String[]{"wrt", "wrf", "er", "ett", "rftt"})); // wertf
        System.out.println(sol.alienOrder(new String[]{"z", "x"}));   // zx
        System.out.println(sol.alienOrder(new String[]{"abc", "ab"})); // "" (invalid prefix)
    }
}

/* COMPLEXITY: Time O(C) total chars, Space O(1) alphabet (<=26 nodes/edges).
   TIPS/GOTCHAS: Don't forget the prefix-violation check ("abc" before "ab" = invalid),
   and only the FIRST differing character between two words yields an edge. */
