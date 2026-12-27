/*
Problem 04: Combinations  [Backtracking | Medium]
LeetCode: 77 - https://leetcode.com/problems/combinations/

--- PROBLEM STATEMENT ---
Given two integers `n` and `k`, return all possible combinations of `k` numbers
chosen from the range [1, n]. You may return the answer in any order.

Constraints:
- 1 <= n <= 20
- 1 <= k <= n

Example:
  Input:  n = 4, k = 2
  Output: [[1,2],[1,3],[1,4],[2,3],[2,4],[3,4]]

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Generate the entire power set of [1..n] (2^n subsets) and keep only those whose
size equals k. This is conceptually simple but does far more work than necessary:
it explores every subset size when we only want size k, costing O(2^n) instead of
O(C(n,k)). For larger n with small k this is hugely wasteful.

--- OPTIMAL (how I'd explain it in an interview) ---
Backtrack building combinations in increasing order using a `start` value. At each
step pick the next number from `start` to `n`, recurse with start = pick+1, and
stop a path the moment its length reaches k. A strong optimization is pruning:
if the numbers still available (n - i + 1) cannot fill the remaining slots
(k - current.size()), abandon the loop early. This visits exactly the C(n,k)
combinations rather than all subsets.
*/

import java.util.ArrayList;
import java.util.List;

class Combinations {
    public List<List<Integer>> combine(int n, int k) {
        List<List<Integer>> result = new ArrayList<>();
        backtrack(1, n, k, new ArrayList<>(), result);
        return result;
    }

    private void backtrack(int start, int n, int k,
                           List<Integer> current, List<List<Integer>> result) {
        if (current.size() == k) {                  // built a full k-combination
            result.add(new ArrayList<>(current));
            return;
        }
        int need = k - current.size();              // how many more we must pick
        // Prune: only iterate while enough numbers remain to complete the combo
        for (int i = start; i <= n - need + 1; i++) {
            current.add(i);                          // choose i
            backtrack(i + 1, n, k, current, result); // next picks come after i
            current.remove(current.size() - 1);      // un-choose
        }
    }

    public static void main(String[] args) {
        Combinations s = new Combinations();
        System.out.println(s.combine(4, 2)); // [[1,2],[1,3],[1,4],[2,3],[2,4],[3,4]]
        System.out.println(s.combine(1, 1)); // [[1]]
    }
}

/* COMPLEXITY: Time O(k * C(n,k)), Space O(k) recursion depth plus output.
   TIPS/GOTCHAS: The pruning bound `i <= n - need + 1` skips branches that can't
   possibly reach length k, a big speedup. Recurse with i+1 for strictly
   increasing picks (no duplicates, no permutations). */
