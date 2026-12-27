/*
Problem 20: Maximum Number of Removable Characters  [Binary Search | Medium]
LeetCode: 1898 - https://leetcode.com/problems/maximum-number-of-removable-characters/

--- PROBLEM STATEMENT ---
You are given two strings s and p where p is a subsequence of s. You are also given a 0-indexed
integer array removable containing a subset of indices of s (removable may not be sorted, but
indices are distinct). You want to choose an integer k (0 <= k <= removable.length) such that,
after removing the characters of s at the FIRST k indices listed in removable, p is still a
subsequence of the resulting string. Return the MAXIMUM k you can choose.
A subsequence keeps relative order but need not be contiguous.
Constraints: 1 <= p.length <= s.length <= 1e5, 0 <= removable.length < s.length, removable indices
distinct and valid, p is guaranteed to be a subsequence of s.

Example:
  Input: s = "abcacb", p = "ab", removable = [3,1,0]
  Output: 2
  Explanation: Removing indices {3,1} (first 2) gives "accb" wait -> remove idx 3 then 1:
               s="abcacb", remove idx1 'b' and idx3 'a' -> "ac_cb" => "accb"? p="ab" still a
               subsequence ('a' at 0, 'b' at end). Removing 3 indices {3,1,0} drops the only 'a'
               that precedes a 'b', so p is no longer a subsequence. Hence max k = 2.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The naive idea is to try k = removable.length, removable.length-1, ..., down to 0; for each k mark
the first k removable indices as removed and check (in O(n)) whether p is still a subsequence of s.
Return the first k that passes. That is O(n) per check times O(n) candidate values = O(n^2), which
is up to 1e10 and far too slow.

--- OPTIMAL (how I'd explain it in an interview) ---
Feasibility is monotonic: if removing the first k indices still leaves p as a subsequence, then
removing the first k-1 (a subset) also does. So binary search on k over [0, removable.length]. For a
candidate k, mark the first k removable indices in a boolean removed[] array, then do a linear
two-pointer subsequence check skipping removed positions. If p is still a subsequence, k is feasible
— try larger; else try smaller. Runtime O(n log m).
*/

class MaximumNumberOfRemovableCharacters {

    public int maximumRemovals(String s, String p, int[] removable) {
        int lo = 0, hi = removable.length, ans = 0;
        while (lo <= hi) {                          // binary search on k (count removed)
            int mid = lo + (hi - lo) / 2;
            if (stillSubsequence(s, p, removable, mid)) {
                ans = mid;                          // feasible -> try to remove more
                lo = mid + 1;
            } else {
                hi = mid - 1;                       // too many removed -> remove fewer
            }
        }
        return ans;
    }

    // Is p still a subsequence of s after removing the first k indices in removable?
    private boolean stillSubsequence(String s, String p, int[] removable, int k) {
        boolean[] removed = new boolean[s.length()];
        for (int i = 0; i < k; i++) {
            removed[removable[i]] = true;           // mark first k removable indices
        }
        int j = 0;                                  // pointer into p
        for (int i = 0; i < s.length() && j < p.length(); i++) {
            if (removed[i]) continue;               // skip removed characters
            if (s.charAt(i) == p.charAt(j)) {
                j++;                                // matched one char of p
            }
        }
        return j == p.length();                     // matched all of p
    }

    public static void main(String[] args) {
        MaximumNumberOfRemovableCharacters s = new MaximumNumberOfRemovableCharacters();
        System.out.println(s.maximumRemovals("abcacb", "ab", new int[]{3, 1, 0}));    // 2
        System.out.println(s.maximumRemovals("abcbddddd", "abcd", new int[]{3, 2, 1, 4, 5, 6})); // 1
        System.out.println(s.maximumRemovals("abcab", "abc", new int[]{0, 1, 2, 3, 4})); // 0
    }
}

/* COMPLEXITY: Time O(n log m) where n = |s|, m = removable.length; Space O(n) for removed[].
   TIPS/GOTCHAS: Mark only the FIRST k indices of removable (order matters, don't sort it).
   The check returns whether ALL of p was matched (j reached p.length). */
