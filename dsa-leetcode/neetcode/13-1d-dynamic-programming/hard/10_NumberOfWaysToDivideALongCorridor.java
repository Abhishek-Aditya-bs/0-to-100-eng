/*
Problem 10: Number of Ways to Divide a Long Corridor  [1-D Dynamic Programming | Hard]
LeetCode: 2147 - https://leetcode.com/problems/number-of-ways-to-divide-a-long-corridor/

--- PROBLEM STATEMENT ---
A corridor is given as a string 'corridor' where each cell is 'S' (a seat) or 'P' (a plant). You
must install dividers so that every section between consecutive dividers (and the two ends)
contains EXACTLY two seats. Dividers are placed between two cells. Return the number of ways to
divide the corridor so each resulting section has exactly two seats, modulo 1e9 + 7. If it cannot
be done, return 0.

Constraints:
  - n == corridor.length, 1 <= n <= 10^5
  - corridor[i] is 'S' or 'P'.

Example:
  Input: corridor = "SSPPSPS"
  Output: 3
  (Seats must be grouped in pairs; the plants between pairs give the divider-placement choices.)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The naive idea is to enumerate every possible set of divider positions (each of the n-1 gaps may
or may not hold a divider, 2^(n-1) subsets) and check whether each induced section contains exactly
two seats. This exponential subset enumeration is infeasible for n up to 10^5. It is correct but
only usable for very short corridors.

--- OPTIMAL (how I'd explain it in an interview) ---
First the total number of seats must be even and at least 2, else the answer is 0. Group the seats
into consecutive pairs: seats 1&2, 3&4, and so on. A divider that separates one pair from the next
can be placed in any of the gaps BETWEEN the second seat of a pair and the first seat of the next
pair - and the number of valid positions equals the number of cells (plants plus the gap) strictly
between those two seats, which is just the count of cells between them. Multiply these gap counts
across all pair boundaries. This is one linear pass, O(n).
*/

class NumberOfWaysToDivideALongCorridor {
    static final int MOD = 1_000_000_007;

    public int numberOfWays(String corridor) {
        // Collect indices of all seats.
        int seatCount = 0;
        long ways = 1;
        int prevSeatIndex = -1; // index of the most recent seat
        int seatsSinceDivider = 0;

        for (int i = 0; i < corridor.length(); i++) {
            if (corridor.charAt(i) != 'S') continue;
            seatCount++;
            seatsSinceDivider++;
            // When we hit the start of a NEW pair (an odd-numbered seat beyond the first),
            // the gap between the previous pair's 2nd seat and this seat gives placement choices.
            if (seatCount % 2 == 1 && seatCount > 1) {
                // Number of cells between prevSeatIndex (2nd seat of previous pair) and i.
                ways = ways * (i - prevSeatIndex) % MOD;
            }
            prevSeatIndex = i;
        }

        // Must have an even, positive number of seats; otherwise no valid division exists.
        if (seatCount == 0 || seatCount % 2 != 0) return 0;
        return (int) ways;
    }

    public static void main(String[] args) {
        NumberOfWaysToDivideALongCorridor s = new NumberOfWaysToDivideALongCorridor();
        System.out.println(s.numberOfWays("SSPPSPS")); // 3
        System.out.println(s.numberOfWays("PPSPSP"));  // 1
        System.out.println(s.numberOfWays("S"));       // 0
    }
}

/* COMPLEXITY: Time O(n), Space O(1).
   TIPS/GOTCHAS: A divider goes between the 2nd seat of one pair and the 1st seat of the next; the
   count of choices is (index of next pair's first seat - index of prev pair's second seat).
   Return 0 if total seats is 0 or odd. Multiply in long before %MOD. */
