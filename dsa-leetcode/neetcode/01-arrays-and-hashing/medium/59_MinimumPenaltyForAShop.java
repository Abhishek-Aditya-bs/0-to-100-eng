/*
Problem 59: Minimum Penalty for a Shop  [Arrays & Hashing | Medium]
LeetCode: 2483 - https://leetcode.com/problems/minimum-penalty-for-a-shop/

--- PROBLEM STATEMENT ---
You are given a 0-indexed string customers of 'N'/'Y' characters: customers[i] == 'Y'
means customers arrive at hour i; 'N' means none arrive. If the shop closes at
hour j (0 <= j <= n), the penalty is:
  - +1 for every hour the shop is OPEN with no customers ('N' at hours < j), and
  - +1 for every hour the shop is CLOSED but customers come ('Y' at hours >= j).
Return the earliest hour j that yields the minimum total penalty.

Constraints:
  1 <= customers.length <= 10^5
  customers[i] is 'N' or 'Y'.

Example:
  Input:  customers = "YYNY"
  Output: 2
  (j=0:3, j=1:2, j=2:1, j=3:2, j=4:1 -> min penalty 1 at the earliest hour j=2)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Try every closing hour j from 0 to n. For each j, count the 'N's among open
hours [0, j) plus the 'Y's among closed hours [j, n), then track the minimum and
the earliest j achieving it. Each j costs an O(n) scan, so the total is O(n^2),
which is too slow for n up to 1e5. The repeated full scans for adjacent j values
are the wasted work.

--- OPTIMAL (how I'd explain it in an interview) ---
Reframe the penalty as a running score. Start with penalty for closing at j=0
(which equals the count of all 'Y's). As we move the closing hour one step to
the right past hour i: a 'Y' that becomes open removes a penalty (-1), and an
'N' that becomes open adds a penalty (+1). Track this running penalty in a
single left-to-right pass, remembering the smallest value and the earliest hour
that produced it. O(n) time, O(1) space. A common compact form just increments
on 'N' and decrements on 'Y'.
*/

class MinimumPenaltyForAShop {

    public int bestClosingTime(String customers) {
        int penalty = 0;          // running penalty relative to closing at hour 0
        int minPenalty = 0;       // best (lowest) penalty seen, starts at j=0 -> 0
        int bestHour = 0;         // earliest hour achieving minPenalty

        for (int i = 0; i < customers.length(); i++) {
            // Extending open hours past hour i:
            //   'Y' now open & served -> one fewer "closed-with-customer" penalty.
            //   'N' now open & idle    -> one more "open-with-no-customer" penalty.
            if (customers.charAt(i) == 'Y') penalty--;
            else penalty += 1;

            // After processing hour i, this corresponds to closing at hour i+1.
            if (penalty < minPenalty) {  // strictly less keeps the earliest hour
                minPenalty = penalty;
                bestHour = i + 1;
            }
        }
        return bestHour;
    }

    public static void main(String[] args) {
        MinimumPenaltyForAShop sol = new MinimumPenaltyForAShop();
        System.out.println(sol.bestClosingTime("YYNY"));  // 2
        System.out.println(sol.bestClosingTime("NNNNN")); // 0
        System.out.println(sol.bestClosingTime("YYYY"));  // 4
    }
}

/* COMPLEXITY: Time O(n), Space O(1).
   TIPS/GOTCHAS: Use STRICTLY-less-than when updating the minimum so the EARLIEST hour wins on ties; initialize min to 0 to allow closing at hour 0. */
