/*
Problem 28: Brace Expansion  [Backtracking | Medium]
LeetCode: 1087 - https://leetcode.com/problems/brace-expansion/
LOCKED (LeetCode Premium): statement reconstructed from public sources.

--- PROBLEM STATEMENT ---
You are given a string s representing a list of words. Each letter in the word
has one or more options:
  - If there is a single letter, it stays as-is.
  - Otherwise, if there are multiple options enclosed in curly braces, it
    represents one of the options, e.g. "{a,b,c}".
Format: braces group comma-separated single letters; outside braces are single
fixed letters. Return all words that can be formed, in lexicographically sorted
order.

Constraints:
  - 1 <= s.length <= 50
  - s consists of curly brackets '{}', commas ',', and lowercase English letters.
  - s is guaranteed to be a valid input with no nesting.
  - There are no two adjacent options groups requiring a separator beyond the braces.

Example:
  Input:  s = "{a,b}c{d,e}f"
  Output: ["acdf","acef","bcdf","bcef"]

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The naive idea is to parse out each group's options, then compute the full
Cartesian product by nested iteration — but since the number of groups is dynamic
you'd need recursion or repeated list-of-lists multiplication anyway. A truly
naive variant generates strings then sorts and dedups, but groups here are
single letters so duplicates aren't really an issue; the main cost is just the
product size. Time is O(product of group sizes * length).

--- OPTIMAL (how I'd explain it in an interview) ---
Two steps. First, parse s into an ordered list of groups, where each group is a
sorted list of candidate letters: a brace "{x,y,z}" becomes its sorted options,
and a bare letter becomes a singleton group. Second, backtrack/DFS over the
groups in order, picking one letter from each group and appending to a current
string; at the last group, emit the assembled word. Because each group is sorted
and we recurse in group order, the generated words come out lexicographically
sorted automatically — no final sort needed. Output size is the product of group
sizes.
*/

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

class BraceExpansion {

    public String[] expand(String s) {
        // Step 1: parse into ordered groups of sorted candidate letters.
        List<List<Character>> groups = parse(s);
        // Step 2: DFS to build all combinations in lexicographic order.
        List<String> result = new ArrayList<>();
        backtrack(groups, 0, new StringBuilder(), result);
        return result.toArray(new String[0]);
    }

    private List<List<Character>> parse(String s) {
        List<List<Character>> groups = new ArrayList<>();
        int i = 0, n = s.length();
        while (i < n) {
            if (s.charAt(i) == '{') {
                // Collect letters until the closing brace, ignoring commas.
                List<Character> group = new ArrayList<>();
                i++; // skip '{'
                while (s.charAt(i) != '}') {
                    if (s.charAt(i) != ',') group.add(s.charAt(i));
                    i++;
                }
                i++; // skip '}'
                Collections.sort(group); // sorted options -> sorted output
                groups.add(group);
            } else {
                // A bare single letter is a singleton group.
                List<Character> group = new ArrayList<>();
                group.add(s.charAt(i));
                groups.add(group);
                i++;
            }
        }
        return groups;
    }

    private void backtrack(List<List<Character>> groups, int idx,
                           StringBuilder sb, List<String> result) {
        if (idx == groups.size()) {
            result.add(sb.toString());
            return;
        }
        // Pick each option (already sorted) from the current group, in order.
        for (char c : groups.get(idx)) {
            sb.append(c);
            backtrack(groups, idx + 1, sb, result);
            sb.deleteCharAt(sb.length() - 1); // undo
        }
    }

    public static void main(String[] args) {
        BraceExpansion sol = new BraceExpansion();
        System.out.println(java.util.Arrays.toString(sol.expand("{a,b}c{d,e}f"))); // [acdf, acef, bcdf, bcef]
        System.out.println(java.util.Arrays.toString(sol.expand("abcd")));         // [abcd]
    }
}

/* COMPLEXITY: Time O(product of group sizes * total length), Space same for the
   output + O(#groups) recursion.
   TIPS/GOTCHAS: Sort each group during parsing so the DFS naturally emits sorted
   words — no separate Collections.sort on the final list needed. */
