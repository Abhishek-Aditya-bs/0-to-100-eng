/*
Problem 70: Time Needed to Buy Tickets  [Arrays & Hashing | Easy]
LeetCode: 2073 - https://leetcode.com/problems/time-needed-to-buy-tickets/

--- PROBLEM STATEMENT ---
There are n people in a queue buying tickets; person i (0-indexed) wants to buy
tickets[i] tickets. Each pass, the person at the front buys ONE ticket then moves to the
back of the line UNLESS they have no tickets left to buy (then they leave). Buying one
ticket takes exactly 1 unit of time. Return the time taken for the person at position k
(0-indexed) to finish buying all their tickets.

Constraints:
  - n == tickets.length
  - 1 <= n <= 100
  - 1 <= tickets[i] <= 100
  - 0 <= k < n

Example:
  Input:  tickets = [2,3,2], k = 2
  Output: 6
  Explanation: Person 2 needs 2 tickets and finishes at time 6.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Simulate the queue round by round: keep cycling indices, decrement the current person's
ticket count by 1 each time they're served (1 time unit), and stop the moment person k's
count reaches 0. This faithfully models the process. Worst case it loops roughly
n * max(tickets) times - O(n * max) time with O(n) state - more work than necessary.

--- OPTIMAL (how I'd explain it in an interview) ---
We can compute the answer in one pass without simulating. Person k finishes after buying
tickets[k] tickets. Consider every other person i and how many of their tickets get
bought before k is done. People at or before k (i <= k) get served in each of the
tickets[k] rounds, so they contribute min(tickets[i], tickets[k]). People after k
(i > k) get one fewer round, contributing min(tickets[i], tickets[k] - 1). Summing these
contributions over everyone gives the total time directly: O(n) time, O(1) space.
*/

class TimeNeededToBuyTickets {

    public int timeRequiredToBuy(int[] tickets, int k) {
        int target = tickets[k]; // Person k must buy exactly this many tickets.
        int time = 0;

        for (int i = 0; i < tickets.length; i++) {
            if (i <= k) {
                // At or before k: served in every one of k's `target` rounds,
                // but capped by how many tickets person i actually wants.
                time += Math.min(tickets[i], target);
            } else {
                // After k: k finishes on the `target`-th round before reaching them,
                // so they are served one fewer round -> cap at (target - 1).
                time += Math.min(tickets[i], target - 1);
            }
        }
        return time;
    }

    public static void main(String[] args) {
        TimeNeededToBuyTickets sol = new TimeNeededToBuyTickets();
        System.out.println(sol.timeRequiredToBuy(new int[]{2, 3, 2}, 2)); // 6
        System.out.println(sol.timeRequiredToBuy(new int[]{5, 1, 1, 1}, 0)); // 8
    }
}

/* COMPLEXITY: Time O(n), Space O(1).  TIPS/GOTCHAS: The subtle part is people AFTER k get (target-1)
   not target, because k stops buying the moment they hit their count and never wraps past them again. */
