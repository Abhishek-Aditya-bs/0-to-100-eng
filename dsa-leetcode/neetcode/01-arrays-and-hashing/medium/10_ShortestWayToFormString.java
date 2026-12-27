/*
Problem 10: Shortest Way to Form String  [Arrays & Hashing | Medium]
LeetCode: 1055 - https://leetcode.com/problems/shortest-way-to-form-string/
LOCKED (LeetCode Premium): statement reconstructed from public sources.

--- PROBLEM STATEMENT ---
A subsequence of a string is formed by deleting zero or more characters without changing the
order of the rest. Given two strings source and target, return the MINIMUM number of
subsequences of source whose concatenation equals target. If it is impossible (target
contains a character not present in source), return -1.

Constraints: 1 <= source.length, target.length <= 1000; lowercase English letters only.

Example:
  Input:  source = "abc", target = "abcbc"
  Output: 2
  Explanation: target "abcbc" = "abc" + "bc"; "abc" and "bc" are both subsequences of source.
               Two subsequences suffice, and one is not enough.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
A naive idea repeatedly matches target against source one pass at a time: each pass walks
source greedily consuming as many target chars as possible, incrementing a counter per pass,
until target is exhausted. Done with plain linear scans this is O(|target| * |source|) in the
worst case (e.g., when each source pass advances target by only one character).

--- OPTIMAL (how I'd explain it in an interview) ---
First, impossibility check: if any character of target is absent from source, return -1.
The greedy core: each subsequence should consume as much of target as possible. Walk a target
pointer; sweep through source matching greedily, and whenever we reach the end of source while
target still remains, start a new subsequence (increment count) and restart from source[0].
To speed up the matching we can precompute, for each position in source and each letter, the
next index of that letter, turning each "advance" into O(1) via binary search / next-position
tables, giving O(|target| * log|source|) or O(|target|) with the table. The simple greedy is
already O(|target|*|source|) worst case and easy to reason about.
*/

class ShortestWayToFormString {

    static int shortestWay(String source, String target) {
        // Impossibility: target must only use characters present in source.
        boolean[] inSource = new boolean[26];
        for (char c : source.toCharArray()) inSource[c - 'a'] = true;
        for (char c : target.toCharArray()) {
            if (!inSource[c - 'a']) return -1;
        }

        int n = source.length();
        int count = 0;      // number of subsequences used
        int t = 0;          // pointer into target

        // Each outer iteration uses one subsequence of source, greedily matching target.
        while (t < target.length()) {
            count++;                       // start a new subsequence pass over source
            int i = 0;
            while (i < n && t < target.length()) {
                if (source.charAt(i) == target.charAt(t)) {
                    t++;                   // matched one target char
                }
                i++;                       // always advance through source
            }
        }
        return count;
    }

    public static void main(String[] args) {
        System.out.println(shortestWay("abc", "abcbc"));   // 2
        System.out.println(shortestWay("abc", "acdbc"));   // -1 ('d' not in source)
        System.out.println(shortestWay("xyz", "xzyxz"));   // 3
    }
}

/* COMPLEXITY: Time O(|target| * |source|) with the simple greedy; Space O(1) (26-letter set).
   TIPS/GOTCHAS: Do the -1 impossibility check up front; each pass must consume the MAX possible
   prefix of the remaining target before starting a new subsequence. */
