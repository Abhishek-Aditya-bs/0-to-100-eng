/*
Problem 35: Minimum Deletions to Make String Balanced  [Greedy | Medium]
LeetCode: 1653 - https://leetcode.com/problems/minimum-deletions-to-make-string-balanced/

--- PROBLEM STATEMENT ---
You are given a string s consisting only of characters 'a' and 'b'. You can delete any number
of characters in s to make s "balanced". s is balanced if there is no pair of indices (i, j)
such that i < j and s[i] = 'b' and s[j] = 'a'. In other words, all 'a's must come before all
'b's. Return the minimum number of deletions needed to make s balanced.

Constraints:
- 1 <= s.length <= 10^5
- s[i] is either 'a' or 'b'.

Example:
Input: s = "aababbab"
Output: 2
Explanation: Delete the characters at positions 2 and 6 -> "aabbbb" (all 'a's before 'b's).

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Try every "split point" k: keep only 'a's in s[0..k) and only 'b's in s[k..n). The deletions
for a split are (number of 'b's before k) + (number of 'a's at or after k); take the minimum
over all k. Computing each split naively is O(n) giving O(n^2) overall. We can do better with
running counts.

--- OPTIMAL (how I'd explain it in an interview) ---
Single-pass DP / greedy. Scan left to right tracking the count of 'b's seen so far and a running
answer = minimum deletions to balance the prefix. When we hit a 'b', it never forces a deletion
yet (it can stay if everything after stays a 'b'), so just increment the b-count. When we hit an
'a', we have a conflict with all preceding 'b's: either delete this 'a' (answer + 1) or delete
all preceding 'b's (bCount). Take the cheaper: answer = min(answer + 1, bCount). O(n) time, O(1)
space.
*/

class MinimumDeletionsToMakeStringBalanced {

    public int minimumDeletions(String s) {
        int bCount = 0;   // number of 'b's seen so far in the prefix
        int answer = 0;   // min deletions to balance the prefix processed so far

        for (int i = 0; i < s.length(); i++) {
            if (s.charAt(i) == 'b') {
                // A 'b' can stay for now; just remember we saw one.
                bCount++;
            } else {
                // An 'a' after some 'b's is a conflict. Cheaper of:
                //  - delete this 'a'      -> answer + 1
                //  - delete all prior 'b's -> bCount
                answer = Math.min(answer + 1, bCount);
            }
        }
        return answer;
    }

    public static void main(String[] args) {
        MinimumDeletionsToMakeStringBalanced sol = new MinimumDeletionsToMakeStringBalanced();
        System.out.println(sol.minimumDeletions("aababbab")); // 2
        System.out.println(sol.minimumDeletions("bbaaaaabb")); // 2
    }
}

/* COMPLEXITY: Time O(n), Space O(1).
   TIPS/GOTCHAS: On 'a', answer = min(answer+1, bCount) elegantly chooses keep-vs-delete without
   ever needing to materialize the split. bCount itself is an upper bound (delete all b's). */
