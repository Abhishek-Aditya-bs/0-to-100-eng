/*
Problem 18: Find Unique Binary String  [Backtracking | Medium]
LeetCode: 1980 - https://leetcode.com/problems/find-unique-binary-string/

--- PROBLEM STATEMENT ---
Given an array of strings nums containing n UNIQUE binary strings each of length
n, return a binary string of length n that does NOT appear in nums. If there are
multiple answers, you may return any of them.

Constraints:
- n == nums.length
- 1 <= n <= 16
- nums[i].length == n
- nums[i] is either '0' or '1'.
- All the strings of nums are unique.

Example:
  Input:  nums = ["01","10"]
  Output: "11"  (also "00" would be valid)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The brute-force idea is to enumerate every binary string of length n (there are
2^n of them) and, for each, check membership against nums. Putting nums into a
hash set makes each check O(n), so the total is O(2^n * n). Since there are only
n strings in nums but 2^n candidates, a missing one is guaranteed to exist for
n >= 1, but enumerating all 2^n is exponential and unnecessary.

--- OPTIMAL (how I'd explain it in an interview) ---
Use Cantor's diagonal argument: build the answer one bit at a time so it differs
from nums[i] at position i. Concretely, the i-th character of the answer is the
flip of nums[i].charAt(i). The resulting string therefore differs from every
nums[i] in at least the i-th position, so it cannot be any of them. This is O(n)
time and O(n) space. (A backtracking variant is to DFS over the 2^n strings and
return the first not in the set, but the diagonal trick is strictly better and is
the intended insight.)
*/

import java.util.HashSet;
import java.util.Set;

class FindUniqueBinaryString {

    // Optimal: Cantor diagonalization -> flip the i-th bit of the i-th string
    public String findDifferentBinaryString(String[] nums) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < nums.length; i++) {
            // Differ from nums[i] at position i: flip that character
            sb.append(nums[i].charAt(i) == '0' ? '1' : '0');
        }
        return sb.toString();
    }

    // Alternative: backtracking that returns the first length-n string not present.
    public String findByBacktracking(String[] nums) {
        Set<String> set = new HashSet<>();
        for (String s : nums) set.add(s);
        return dfs(nums.length, new StringBuilder(), set);
    }

    private String dfs(int n, StringBuilder sb, Set<String> set) {
        if (sb.length() == n) {
            return set.contains(sb.toString()) ? null : sb.toString();
        }
        for (char c = '0'; c <= '1'; c++) {
            sb.append(c);
            String res = dfs(n, sb, set);
            sb.deleteCharAt(sb.length() - 1);
            if (res != null) return res; // found a missing string
        }
        return null;
    }

    public static void main(String[] args) {
        FindUniqueBinaryString sol = new FindUniqueBinaryString();
        System.out.println("[01,10]      -> " + sol.findDifferentBinaryString(new String[]{"01", "10"}));        // 11
        System.out.println("[111,011,001]-> " + sol.findDifferentBinaryString(new String[]{"111", "011", "001"})); // diagonal flip
        System.out.println("backtrack    -> " + sol.findByBacktracking(new String[]{"01", "10"}));
    }
}

/* COMPLEXITY: Time O(n) (diagonal) vs O(2^n * n) (backtracking), Space O(n).
   TIPS/GOTCHAS: The diagonal trick is the key insight; flipping nums[i].charAt(i) guarantees the result differs from every input. */
