/*
Problem 02: Lemonade Change  [Greedy | Easy]
LeetCode: 860 - https://leetcode.com/problems/lemonade-change/

--- PROBLEM STATEMENT ---
At a lemonade stand each lemonade costs $5. Customers line up and pay with a $5, $10, or
$20 bill (given in order in array `bills`). Each customer buys exactly one lemonade and
gives you one bill; you must give correct change so they net pay $5. You start with no
change. Return true if you can give every customer correct change in order, else false.
Constraints: 1 <= bills.length <= 10^5, bills[i] is 5, 10, or 20.
Example: Input bills = [5,5,5,10,20] -> Output true.
(Take three $5s, give a $5 back for the $10, then give $10+$5 back for the $20.)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
A naive idea is, at each $20, to enumerate which combination of stored bills to hand back as
change (either a $10+$5 or three $5s) by searching the available bills. Tracking the full
multiset of bills and exploring change combinations adds overhead and possible backtracking,
roughly O(n) with a clumsy constant factor, and is easy to get wrong on ordering. There is
no real need to store individual bills since only the counts of $5 and $10 matter.

--- OPTIMAL (how I'd explain it in an interview) ---
Only $5 and $10 bills are ever useful as change ($20 bills can never be given out), so I
just keep counts `five` and `ten`. For a $5 I bank it. For a $10 I need one $5 (refuse if
none). For a $20 I greedily prefer giving a $10 + $5 (saving $5 bills, which are more
flexible) and fall back to three $5s; if neither is possible, return false. Greedy works
because a $5 is strictly more reusable than a $10. This is O(n) time, O(1) space.
*/

class LemonadeChange {
    static boolean lemonadeChange(int[] bills) {
        int five = 0, ten = 0; // we never need to count $20s, they are useless as change
        for (int b : bills) {
            if (b == 5) {
                five++;                 // no change needed, bank the $5
            } else if (b == 10) {
                if (five == 0) return false; // need a $5 to make $5 change
                five--;
                ten++;
            } else { // b == 20, owe $15 change
                if (ten > 0 && five > 0) { // prefer $10 + $5 to preserve flexible $5s
                    ten--;
                    five--;
                } else if (five >= 3) {    // fall back to three $5s
                    five -= 3;
                } else {
                    return false;          // cannot make $15 change
                }
            }
        }
        return true;
    }

    public static void main(String[] args) {
        System.out.println(lemonadeChange(new int[]{5, 5, 5, 10, 20})); // true
        System.out.println(lemonadeChange(new int[]{5, 5, 10, 10, 20})); // false
    }
}

/* COMPLEXITY: Time O(n), Space O(1).
   TIPS/GOTCHAS: For a $20 always try $10+$5 before 3x$5 — hoarding $5s is the greedy key.
   $20 bills never help as change so don't bother counting them. */
