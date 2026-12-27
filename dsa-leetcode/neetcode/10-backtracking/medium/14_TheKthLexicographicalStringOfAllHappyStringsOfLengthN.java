/*
Problem 14: The k-th Lexicographical String of All Happy Strings of Length n  [Backtracking | Medium]
LeetCode: 1415 - https://leetcode.com/problems/the-k-th-lexicographical-string-of-all-happy-strings-of-length-n/

--- PROBLEM STATEMENT ---
A "happy string" is a string that:
  - consists only of letters from the set {'a', 'b', 'c'}, and
  - has no two consecutive equal characters (s[i] != s[i+1] for all valid i).
Given two integers n and k, consider the list of all happy strings of length n
sorted in lexicographical order. Return the k-th string of that list (1-indexed),
or an empty string "" if there are fewer than k happy strings of length n.

Constraints:
- 1 <= n <= 10
- 1 <= k <= 100

Example:
  Input:  n = 1, k = 3
  Output: "c"
  Explanation: The happy strings of length 1 are ["a","b","c"]; the 3rd is "c".

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The straightforward approach is to generate every happy string of length n via
backtracking (at each position pick any of a/b/c that differs from the previous
character), collect them all into a list which is already produced in
lexicographical order if we always try 'a' before 'b' before 'c', then return
the (k-1)-th element if it exists. The total count is 3 * 2^(n-1), so for n up to
10 that is at most ~1536 strings each of length n, which is small but does build
and store the entire list.

--- OPTIMAL (how I'd explain it in an interview) ---
We do not need to store all strings: do DFS trying characters in sorted order
('a','b','c') and skipping the previous character. Each time we complete a
length-n string we decrement k; when k hits 0 we have found the answer and stop
the recursion early. Because we explore in lexicographic order, the k-th
completed string is exactly the answer. There is also a pure counting/math
approach (each branch below a prefix has a known fixed count), but the early-exit
backtracking is simplest and fast enough given the tiny limits.
*/

class TheKthLexicographicalStringOfAllHappyStringsOfLengthN {

    private String answer = "";
    private int remaining; // counts down k; when it reaches 0 we found the kth string

    public String getHappyString(int n, int k) {
        remaining = k;
        dfs(n, new StringBuilder());
        return answer;
    }

    private void dfs(int n, StringBuilder sb) {
        if (!answer.isEmpty()) return; // already found -> stop exploring
        // Base case: a complete happy string of length n
        if (sb.length() == n) {
            remaining--;                  // one more happy string seen, in lex order
            if (remaining == 0) {         // this is the kth one
                answer = sb.toString();
            }
            return;
        }
        // Try 'a','b','c' in sorted order so completed strings appear lexicographically
        for (char c = 'a'; c <= 'c'; c++) {
            // Skip if it would equal the previous character (no two consecutive equal)
            if (sb.length() > 0 && sb.charAt(sb.length() - 1) == c) continue;
            sb.append(c);            // choose
            dfs(n, sb);              // explore
            sb.deleteCharAt(sb.length() - 1); // un-choose
            if (!answer.isEmpty()) return;    // short-circuit once answer is set
        }
    }

    public static void main(String[] args) {
        TheKthLexicographicalStringOfAllHappyStringsOfLengthN sol =
            new TheKthLexicographicalStringOfAllHappyStringsOfLengthN();
        System.out.println("n=1,k=3 -> " + sol.getHappyString(1, 3)); // c
        System.out.println("n=1,k=4 -> " + new TheKthLexicographicalStringOfAllHappyStringsOfLengthN().getHappyString(1, 4)); // "" (only 3 exist)
        System.out.println("n=3,k=9 -> " + new TheKthLexicographicalStringOfAllHappyStringsOfLengthN().getHappyString(3, 9)); // cab
    }
}

/* COMPLEXITY: Time O(3 * 2^(n-1)) worst case to enumerate (early-exit usually far less), Space O(n) recursion depth.
   TIPS/GOTCHAS: Try characters in 'a'<'b'<'c' order for lexicographic guarantee; return "" when k exceeds the count. */
