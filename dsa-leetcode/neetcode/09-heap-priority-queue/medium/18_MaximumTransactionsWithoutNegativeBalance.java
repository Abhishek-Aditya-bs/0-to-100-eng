/*
Problem 18: Maximum Transactions Without Negative Balance  [Heap / Priority Queue | Medium]
LeetCode: 3711 - https://leetcode.com/problems/maximum-transactions-without-negative-balance/
LOCKED (LeetCode Premium): statement reconstructed from public sources.

--- PROBLEM STATEMENT ---
You are given an integer array transactions, where transactions[i] is the amount of the i-th
transaction: a positive value is money received, a negative value is money sent. The account starts at
balance 0 and the balance must NEVER become negative. You process transactions in the given order but
may SKIP any subset of them. Return the maximum number of transactions that can be performed such that
the running balance stays >= 0 at all times.
Constraints (typical): 1 <= transactions.length <= 1e5; values fit in 32-bit signed int.

Example:
  Input:  transactions = [2,-5,3,-1,-2]
  Output: 4
  Explanation: keep [2,3,-1,-2]; balance goes 0 -> 2 -> 5 -> 4 -> 2 (skipping the -5). 4 transactions.
  Input:  transactions = [-1,-2,-3]
  Output: 0   (any single negative would drive the balance below zero).

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Try every subset of transactions, and for each subset (keeping original order) simulate the running
balance to verify it never goes negative, tracking the largest valid subset size. There are 2^n subsets
and each check is O(n), so this is O(n * 2^n) — exponential and only viable for tiny inputs. It captures
the definition exactly but is hopelessly slow at scale.

--- OPTIMAL (how I'd explain it in an interview) ---
Greedy with a min-heap. Walk left to right tentatively including every transaction, maintaining the
running balance and pushing each included amount onto a min-heap. Whenever the balance dips below 0, the
cheapest fix is to retroactively cancel the most negative transaction included so far: pop the heap
minimum, undo its effect (subtract it from the balance, which raises the balance since it's negative),
and drop the kept-count by one. Repeat the eviction until the balance is non-negative again. Removing the
smallest (most negative) amount maximizes recovered balance per removal, so we keep as many as possible.
Answer = n minus total removals. O(n log n).
*/

import java.util.PriorityQueue;

class MaximumTransactionsWithoutNegativeBalance {

    public int maxTransactions(int[] transactions) {
        // Min-heap of the amounts currently kept; the smallest (most negative) is the best to evict.
        PriorityQueue<Integer> kept = new PriorityQueue<>();
        long balance = 0;          // running balance of kept transactions
        int count = transactions.length; // start by assuming we keep everything

        for (int x : transactions) {
            balance += x;          // tentatively include this transaction
            kept.offer(x);

            // If balance went negative, evict the most negative kept transaction(s) until valid.
            while (balance < 0) {
                int evict = kept.poll();   // smallest amount kept so far
                balance -= evict;          // undo it (subtracting a negative raises balance)
                count--;                   // one fewer transaction performed
            }
        }
        return count;
    }

    public static void main(String[] args) {
        MaximumTransactionsWithoutNegativeBalance s = new MaximumTransactionsWithoutNegativeBalance();
        System.out.println(s.maxTransactions(new int[]{2, -5, 3, -1, -2})); // 4
        System.out.println(s.maxTransactions(new int[]{-1, -2, -3}));       // 0
        System.out.println(s.maxTransactions(new int[]{5, -3, -3, 2}));     // 4
    }
}

/* COMPLEXITY: Time O(n log n), Space O(n) for the heap.
   TIPS/GOTCHAS: When balance < 0, always evict the SMALLEST (most negative) kept amount — that recovers
   the most balance per removal and keeps the count maximal. Subtracting a negative value raises balance.
   Use long for the running balance to be safe against intermediate overflow. */
