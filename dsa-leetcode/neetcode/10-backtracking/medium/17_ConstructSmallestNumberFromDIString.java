/*
Problem 17: Construct Smallest Number From DI String  [Backtracking | Medium]
LeetCode: 2375 - https://leetcode.com/problems/construct-smallest-number-from-di-string/

--- PROBLEM STATEMENT ---
You are given a 0-indexed string pattern of length n consisting of the characters
'I' (increasing) and 'D' (decreasing). A 0-indexed string num of length n+1 is
created using the following conditions:
  - num consists of the digits '1' to '9', where each digit is used AT MOST once.
  - If pattern[i] == 'I', then num[i] < num[i+1].
  - If pattern[i] == 'D', then num[i] > num[i+1].
Return the lexicographically smallest possible string num that meets the
conditions.

Constraints:
- 1 <= pattern.length <= 8
- pattern consists of only 'I' and 'D' characters.

Example:
  Input:  pattern = "IIIDIDDD"
  Output: "123549876"

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Since digits come from 1-9 used at most once and the result has length n+1 (<=9),
the brute-force approach is to generate permutations of n+1 distinct digits from
1..9, check each against the I/D pattern, and keep the smallest valid one. There
are up to 9!/(9-(n+1))! permutations, which for the max length is 9! = 362880
candidates; manageable but wasteful since most fail the pattern.

--- OPTIMAL (how I'd explain it in an interview) ---
Use backtracking that always tries the smallest available digit first, so the
first complete valid string found is automatically the lexicographically
smallest. Build num position by position: at each step pick an unused digit that
satisfies the local I/D relation with the previously placed digit (greater than
prev for 'I', less than prev for 'D'). Because we try digits 1..9 in ascending
order and stop at the first full solution, we get the minimum without comparing
all candidates. (A neat stack-based O(n) trick also exists, but the
smallest-first backtracking directly fits this category and the tiny limits.)
*/

class ConstructSmallestNumberFromDIString {

    private String answer = null;

    public String smallestNumber(String pattern) {
        boolean[] used = new boolean[10]; // used[d] = digit d already placed
        dfs(pattern, 0, new StringBuilder(), used);
        return answer;
    }

    private void dfs(String pattern, int pos, StringBuilder sb, boolean[] used) {
        if (answer != null) return; // first full solution is the smallest -> stop
        // Base case: placed n+1 digits (one more than pattern length)
        if (sb.length() == pattern.length() + 1) {
            answer = sb.toString();
            return;
        }
        // Try digits 1..9 in ascending order to guarantee lexicographically smallest first
        for (int d = 1; d <= 9; d++) {
            if (used[d]) continue;
            if (sb.length() > 0) {
                int prev = sb.charAt(sb.length() - 1) - '0';
                char rel = pattern.charAt(sb.length() - 1); // relation between prev and this digit
                if (rel == 'I' && d < prev) continue; // 'I' needs prev < d
                if (rel == 'D' && d > prev) continue; // 'D' needs prev > d
            }
            used[d] = true;                  // choose
            sb.append((char) ('0' + d));
            dfs(pattern, pos + 1, sb, used); // explore
            sb.deleteCharAt(sb.length() - 1); // un-choose (backtrack)
            used[d] = false;
            if (answer != null) return;       // short-circuit
        }
    }

    public static void main(String[] args) {
        ConstructSmallestNumberFromDIString sol = new ConstructSmallestNumberFromDIString();
        System.out.println("IIIDIDDD -> " + sol.smallestNumber("IIIDIDDD")); // 123549876
        System.out.println("DDD      -> " + new ConstructSmallestNumberFromDIString().smallestNumber("DDD"));      // 4321
    }
}

/* COMPLEXITY: Time O(9!) worst case to search (early-exit on first valid makes it far less), Space O(n) recursion.
   TIPS/GOTCHAS: Trying digits ascending + stopping at first full string yields the smallest automatically. Result length is n+1. */
