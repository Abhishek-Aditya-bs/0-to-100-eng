/*
Problem 08: Decode Ways  [1-D Dynamic Programming | Medium]
LeetCode: 91 - https://leetcode.com/problems/decode-ways/

--- PROBLEM STATEMENT ---
A message of digits is encoded with the mapping 'A'->"1", 'B'->"2", ..., 'Z'->"26".
Given a string s of digits, return the number of ways to decode it. For example "12" can
be decoded as "AB" (1 2) or "L" (12). Leading zeros are invalid: "0" maps to nothing,
"06" is not a valid encoding of 6.
Constraints: 1 <= s.length <= 100; s contains only digits and may contain leading zeros.

Example:
  Input:  s = "226"
  Output: 3      ("BZ"=2 26, "VF"=22 6, "BBF"=2 2 6)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The naive idea recurses from index 0: at each position, consume one digit (if 1-9) or two
digits (if they form 10-26), summing the ways from each valid branch. This is essentially a
Fibonacci-shaped recursion tree, so without caching it runs in exponential O(2^n) time and
O(n) stack. The overlapping subproblems (same suffix decoded repeatedly) make it wasteful.

--- OPTIMAL (how I'd explain it in an interview) ---
Define dp[i] = number of ways to decode the prefix s[0..i-1]. Transition: if s[i-1] is not
'0', a single-digit decode adds dp[i-1]; if the two digits s[i-2..i-1] form a value in
[10,26], a two-digit decode adds dp[i-2]. Base: dp[0]=1 (empty string, one way). Since
each state depends only on the previous two, I collapse to two rolling variables for O(n)
time and O(1) space. Watch the '0' cases: a lone '0' that can't pair yields 0 ways.
*/

class DecodeWays {

    public int numDecodings(String s) {
        if (s == null || s.isEmpty() || s.charAt(0) == '0') return 0;
        int twoBack = 1; // dp[i-2]: empty prefix = 1 way
        int oneBack = 1; // dp[i-1]: first char valid (checked above) = 1 way
        for (int i = 1; i < s.length(); i++) {
            int cur = 0;
            // Single-digit decode valid if current char isn't '0'
            if (s.charAt(i) != '0') {
                cur += oneBack;
            }
            // Two-digit decode valid if s[i-1..i] forms 10..26
            int twoDigit = (s.charAt(i - 1) - '0') * 10 + (s.charAt(i) - '0');
            if (twoDigit >= 10 && twoDigit <= 26) {
                cur += twoBack;
            }
            twoBack = oneBack; // shift window
            oneBack = cur;
        }
        return oneBack;
    }

    public static void main(String[] args) {
        DecodeWays s = new DecodeWays();
        System.out.println(s.numDecodings("226")); // 3
        System.out.println(s.numDecodings("06"));  // 0 (leading zero invalid)
    }
}

/* COMPLEXITY: Time O(n), Space O(1).
   TIPS/GOTCHAS: The tricky cases are '0's: "10","20" decode (one way), but "30","00" or a
   leading '0' decode to 0. If cur becomes 0 mid-string (e.g., stranded '0'), the answer is 0. */
