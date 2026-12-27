/*
Problem 15: String Compression II  [2-D Dynamic Programming | Hard]
LeetCode: 1531 - https://leetcode.com/problems/string-compression-ii/

--- PROBLEM STATEMENT ---
Run-length encoding (RLE) compresses a string by replacing each maximal run of a repeated
character c of length L with c if L==1, else c followed by L (e.g. "aaabcccd" -> "a3bc3d";
note the count "1" is omitted). Given a string s and an integer k, you may delete at most k
characters. Return the minimum possible LENGTH of the run-length encoded form of the
remaining string after optimally deleting up to k characters.

Constraints:
- 1 <= s.length <= 100
- 0 <= k <= s.length
- s consists of lowercase English letters

Example:
  Input: s = "aaabcccd", k = 2
  Output: 4
  (Delete 'b' and 'd' to get "aaaccc" -> "a3c3" of length 4.)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Try every subset of up to k characters to delete (C(n,0)+...+C(n,k) choices), build the
remaining string, run-length encode it, and track the minimum encoded length. This is
exponential / combinatorial, completely infeasible for n up to 100 and any moderate k.

--- OPTIMAL (how I'd explain it in an interview) ---
DP over (index i, deletions left k). dp(i,k) = min encoded length of s[i:] with k deletions
allowed. At i, either delete s[i] (recurse i+1, k-1) or keep s[i] as the start of a run:
scan forward, greedily keeping characters equal to s[i] and deleting the others (up to budget),
counting how many we keep; the encoded cost of a run of length cnt is 1 + digits(cnt). Take
the min. Memoize on (i,k). Time O(n^2 * k), space O(n*k).
*/

class StringCompressionII {
    Integer[][] memo;
    char[] s;
    int n;

    public int getLengthOfOptimalCompression(String str, int k) {
        s = str.toCharArray();
        n = s.length;
        memo = new Integer[n + 1][k + 1];
        return dp(0, k);
    }

    // min encoded length of s[i..] when allowed to delete up to k chars
    private int dp(int i, int k) {
        if (k < 0) return Integer.MAX_VALUE / 2; // invalid
        if (n - i <= k) return 0;                // can delete everything remaining
        if (memo[i][k] != null) return memo[i][k];

        // Option 1: delete s[i]
        int best = dp(i + 1, k - 1);

        // Option 2: keep s[i] as the head of a run; greedily keep matching chars,
        // delete the non-matching ones within budget.
        int cnt = 0;       // how many chars equal to s[i] we keep
        int del = 0;       // how many differing chars we delete
        for (int j = i; j < n; j++) {
            if (s[j] == s[i]) {
                cnt++;
            } else {
                del++;
                if (del > k) break; // out of deletion budget for this run
            }
            // encode this run of length cnt; cost = 1 char + digits of count (count 1 omitted)
            int runCost = 1 + rleDigits(cnt);
            best = Math.min(best, runCost + dp(j + 1, k - del));
        }
        return memo[i][k] = best;
    }

    // number of extra digit-chars RLE writes for a run of length cnt
    private int rleDigits(int cnt) {
        if (cnt == 1) return 0;        // "a"
        if (cnt < 10) return 1;        // "a9"
        if (cnt < 100) return 2;       // "a99"
        return 3;                      // up to "a100"
    }

    public static void main(String[] args) {
        StringCompressionII s = new StringCompressionII();
        System.out.println(s.getLengthOfOptimalCompression("aaabcccd", 2)); // 4
        System.out.println(s.getLengthOfOptimalCompression("aabbaa", 2));   // 2
        System.out.println(s.getLengthOfOptimalCompression("aaaaaaaaaaa", 0)); // 3 ("a11")
    }
}

/* COMPLEXITY: Time O(n^2 * k), Space O(n*k).
   TIPS/GOTCHAS: Run-length count "1" is omitted, so digit cost jumps at 1->2 and at the
   10/100 boundaries. The keep-branch scans forward deleting only differing chars greedily. */
