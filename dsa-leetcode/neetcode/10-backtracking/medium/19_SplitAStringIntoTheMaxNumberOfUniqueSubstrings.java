/*
Problem 19: Split a String Into the Max Number of Unique Substrings  [Backtracking | Medium]
LeetCode: 1593 - https://leetcode.com/problems/split-a-string-into-the-max-number-of-unique-substrings/

--- PROBLEM STATEMENT ---
Given a string s, return the maximum number of unique substrings that the given
string can be split into. You can split string s into any list of non-empty
substrings, where the concatenation of the substrings forms the original string.
However, you must split the substrings such that all of them are UNIQUE.

Constraints:
- 1 <= s.length <= 16
- s contains only lowercase English letters.

Example:
  Input:  s = "ababccc"
  Output: 5
  Explanation: One way is ['a','b','ab','c','cc'] -> 5 unique substrings.
  ['ab','a','b','c','cc'] also gives 5; you cannot do better.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The brute-force idea is to consider every way to place cuts between characters
(2^(n-1) cut placements), and for each full partition check that all pieces are
distinct, tracking the maximum count of pieces over valid partitions. Each
partition costs O(n) to validate uniqueness, so the total is about O(n * 2^n).
This builds entire partitions before discovering a duplicate, doing redundant
work on branches that are already doomed.

--- OPTIMAL (how I'd explain it in an interview) ---
Use backtracking with a HashSet of substrings used so far. Walk a start index;
for each possible next substring [start, end], only recurse if that substring is
not already in the set (the uniqueness constraint), add it, explore the
remainder, then remove it on the way back. Track the best (largest) set size
reached when start hits the end of the string. A simple but effective prune:
since each remaining character can add at most one new substring, stop a branch
early if current_count + remaining_chars cannot beat the best found so far.
*/

import java.util.HashSet;
import java.util.Set;

class SplitAStringIntoTheMaxNumberOfUniqueSubstrings {

    private int best = 0;

    public int maxUniqueSplit(String s) {
        best = 0;
        backtrack(s, 0, new HashSet<>());
        return best;
    }

    private void backtrack(String s, int start, Set<String> seen) {
        // Prune: even if every remaining char became its own substring, can we beat best?
        if (seen.size() + (s.length() - start) <= best) return;
        // Base case: consumed whole string -> seen.size() is a valid split count
        if (start == s.length()) {
            best = Math.max(best, seen.size());
            return;
        }
        // Try each next substring s[start..end]
        for (int end = start + 1; end <= s.length(); end++) {
            String piece = s.substring(start, end);
            if (seen.contains(piece)) continue; // must stay unique
            seen.add(piece);            // choose
            backtrack(s, end, seen);    // explore remainder
            seen.remove(piece);         // un-choose (backtrack)
        }
    }

    public static void main(String[] args) {
        SplitAStringIntoTheMaxNumberOfUniqueSubstrings sol =
            new SplitAStringIntoTheMaxNumberOfUniqueSubstrings();
        System.out.println("ababccc -> " + sol.maxUniqueSplit("ababccc")); // 5
        System.out.println("aba     -> " + sol.maxUniqueSplit("aba"));     // 2
        System.out.println("aa      -> " + sol.maxUniqueSplit("aa"));      // 1
    }
}

/* COMPLEXITY: Time O(2^n * n) worst case (cut combos x substring work), Space O(n) for the set + recursion.
   TIPS/GOTCHAS: HashSet enforces uniqueness; the "size + remaining <= best" prune meaningfully cuts the search tree. */
