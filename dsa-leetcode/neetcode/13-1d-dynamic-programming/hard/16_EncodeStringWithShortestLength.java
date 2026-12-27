/*
Problem 16: Encode String with Shortest Length  [1-D Dynamic Programming | Hard]
LeetCode: 471 - https://leetcode.com/problems/encode-string-with-shortest-length/
LOCKED (LeetCode Premium): statement reconstructed from public sources.

--- PROBLEM STATEMENT ---
Given a string s, encode it such that its encoded length is the shortest. The encoding rule
is: k[encoded_string], where the encoded_string inside the square brackets is repeated exactly
k times. k is a positive integer. If an encoding does not make the string shorter (or is equal
length), do NOT encode it; return the original. If multiple shortest solutions exist, return
any of them.

Constraints:
  - 1 <= s.length <= 150
  - s consists of only lowercase English letters

Example:
  Input:  s = "aaaaaaaaaa"   (10 a's)
  Output: "10[a]"
  Explanation: "10[a]" has length 5 < 10, so it's a valid shorter encoding.
               (For "aaa" the encoding "3[a]" is length 4 > 3, so we keep "aaa".)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
For the whole string, try every way to either (a) split it into two halves and encode each
recursively, or (b) detect a repeating pattern and write it as k[pattern]. Naively recursing
on all substrings and split points without caching re-solves the same substrings many times,
leading to exponential blowup over the O(n^2) distinct substrings.

--- OPTIMAL (how I'd explain it in an interview) ---
Interval DP: dp[i][j] = the shortest encoding of substring s[i..j]. For each interval, first
set dp[i][j] to the raw substring. Then (1) try every split point and concatenate dp[i][mid]
with dp[mid+1][j], keeping the shorter; and (2) check if the substring is built from a repeated
block: find the smallest repeating unit via the "(s+s).indexOf(s, 1)" trick, and if it repeats,
replace it with count[encodingOfTheUnit] using the already-computed dp of that shorter unit.
Process intervals by increasing length so sub-results are ready. O(n^3) over O(n^2) intervals.
*/

class EncodeStringWithShortestLength {

    public String encode(String s) {
        int n = s.length();
        String[][] dp = new String[n][n]; // dp[i][j] = shortest encoding of s[i..j]

        // Build by increasing substring length.
        for (int len = 1; len <= n; len++) {
            for (int i = 0; i + len - 1 < n; i++) {
                int j = i + len - 1;
                String sub = s.substring(i, j + 1);
                dp[i][j] = sub; // default: the raw substring itself

                if (len < 5) continue; // any k[...] encoding needs at least length 5 to be shorter

                // (1) Try collapsing a repeating pattern FIRST: smallest repeating unit of `sub`.
                // Doing this before the split lets a clean k[unit] win over an equal-length split
                // (e.g. "10[a]" preferred over "a9[a]").
                int unitLen = findRepeatUnit(sub);
                if (unitLen < sub.length()) {
                    int count = sub.length() / unitLen;
                    // Reuse the already-computed shortest encoding of the unit substring.
                    String unitEnc = dp[i][i + unitLen - 1];
                    String repeated = count + "[" + unitEnc + "]";
                    if (repeated.length() < dp[i][j].length()) dp[i][j] = repeated;
                }

                // (2) Try splitting into two parts and using their encodings.
                for (int mid = i; mid < j; mid++) {
                    String combined = dp[i][mid] + dp[mid + 1][j];
                    if (combined.length() < dp[i][j].length()) dp[i][j] = combined;
                }
            }
        }
        return dp[0][n - 1];
    }

    // Returns the length of the smallest repeating unit of `str`.
    // If str is not a pure repetition, returns str.length().
    private int findRepeatUnit(String str) {
        // (str+str).indexOf(str,1) gives the smallest shift that maps str onto itself.
        int idx = (str + str).indexOf(str, 1);
        return idx; // idx == str.length() when there's no smaller repeating unit
    }

    public static void main(String[] args) {
        EncodeStringWithShortestLength s = new EncodeStringWithShortestLength();
        System.out.println(s.encode("aaaaaaaaaa")); // 10[a]
        System.out.println(s.encode("aaa"));         // aaa  (no shorter encoding)
        System.out.println(s.encode("aabcaabcd"));   // 2[aabc]d  (or equivalent shortest)
    }
}

/* COMPLEXITY: Time O(n^3) over O(n^2) intervals with O(n) split scan, Space O(n^2).
   TIPS/GOTCHAS: Reuse dp[i][i+unitLen-1] for the repeated unit's encoding (not the raw unit),
   so nested patterns compress. The (str+str).indexOf(str,1) trick finds the minimal period cheaply. */
