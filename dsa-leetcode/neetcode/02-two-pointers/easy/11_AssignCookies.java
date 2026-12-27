/*
Problem 11: Assign Cookies  [Two Pointers | Easy]
LeetCode: 455 - https://leetcode.com/problems/assign-cookies/

--- PROBLEM STATEMENT ---
You are a parent who wants to give cookies to your children. Each child i has a
greed factor g[i] (the minimum size of a cookie that will content the child).
Each cookie j has a size s[j]. If s[j] >= g[i], cookie j can be assigned to child
i and that child will be content. Each child gets at most one cookie. Maximize the
number of content children and return that maximum number.

Constraints:
  1 <= g.length <= 3 * 10^4, 0 <= s.length <= 3 * 10^4
  1 <= g[i], s[j] <= 2^31 - 1

Example:
  Input:  g = [1,2,3], s = [1,1]
  Output: 1
  (Only the child with greed 1 can be satisfied by a size-1 cookie.)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
For each child, scan every unused cookie looking for one large enough, mark it used,
and increment the count. Without ordering you may waste a big cookie on a low-greed
child that a smaller cookie could have satisfied, so to be correct you'd try all
assignments / matchings. A naive matching over all pairs is O(n*m) per pass and the
exhaustive version blows up combinatorially. This is wasteful because we re-scan
cookies repeatedly and don't exploit any ordering.

--- OPTIMAL (how I'd explain it in an interview) ---
Greedy + two pointers. Sort both greed factors and cookie sizes ascending. Walk a
pointer through children (i) and cookies (j): always try to satisfy the least greedy
remaining child with the smallest cookie that fits. If the current cookie satisfies
the current child, advance both pointers and count one content child; otherwise the
cookie is too small for everyone remaining, so discard it (advance j only). Giving the
smallest sufficient cookie to the least greedy child is provably optimal.
*/

import java.util.Arrays;

class AssignCookies {

    public int findContentChildren(int[] g, int[] s) {
        Arrays.sort(g); // sort children by greed factor ascending
        Arrays.sort(s); // sort cookies by size ascending

        int child = 0; // pointer into children (greed)
        int cookie = 0; // pointer into cookies (size)
        int content = 0; // count of satisfied children

        // Walk both arrays once
        while (child < g.length && cookie < s.length) {
            if (s[cookie] >= g[child]) {
                // current cookie satisfies current (least greedy) child
                content++;
                child++; // move to next child
            }
            // either way this cookie is consumed/discarded
            cookie++;
        }
        return content;
    }

    public static void main(String[] args) {
        AssignCookies sol = new AssignCookies();
        System.out.println(sol.findContentChildren(new int[]{1, 2, 3}, new int[]{1, 1})); // 1
        System.out.println(sol.findContentChildren(new int[]{1, 2}, new int[]{1, 2, 3})); // 2
    }
}

/* COMPLEXITY: Time O(n log n + m log m) for sorts (linear two-pointer pass after),
   Space O(1) extra (sort in place). TIPS/GOTCHAS: Sort BOTH arrays; always feed the
   smallest sufficient cookie to the least greedy child to avoid wasting big cookies. */
