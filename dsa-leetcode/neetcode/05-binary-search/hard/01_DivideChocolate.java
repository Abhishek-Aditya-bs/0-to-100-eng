/*
Problem 01: Divide Chocolate  [Binary Search | Hard]
LeetCode: 1231 - https://leetcode.com/problems/divide-chocolate/
LOCKED (LeetCode Premium): statement reconstructed from public sources.

--- PROBLEM STATEMENT ---
You have one chocolate bar made of chunks; chunk i has sweetness sweetness[i].
You will share it with K friends by making K cuts, producing K+1 pieces, where each
piece is a contiguous block of chunks. Being generous, you keep the piece with the
MINIMUM total sweetness. Return the MAXIMUM total sweetness of the piece you can keep
by cutting optimally (i.e. maximize the minimum piece).
Constraints:
  0 <= K < sweetness.length <= 10^4
  1 <= sweetness[i] <= 10^5
Example:
  Input: sweetness = [1,2,3,4,5,6,7,8,9], K = 5
  Output: 6   (one optimal split: [1,2,3],[4,5],[6],[7],[8],[9] -> min piece = 6)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The naive idea is to try every possible way to place K cuts among the N-1 gaps, compute
each partition's minimum-sweetness piece, and take the maximum over all partitions.
That is choosing K positions out of N-1, which is combinatorial: C(N-1, K) partitions,
each costing O(N) to evaluate. This blows up exponentially and is hopeless for N = 10^4,
so it is only a conceptual baseline, not a runnable solution.

--- OPTIMAL (how I'd explain it in an interview) ---
This is a classic "maximize the minimum" problem, so I binary search on the ANSWER: the
candidate minimum sweetness x I want every piece to reach. The feasibility check is greedy:
walk left to right accumulating sweetness; whenever the running sum reaches x, I close a
piece and reset. If I can form at least K+1 such pieces, x is achievable. Feasibility is
monotonic (smaller x is easier), so I search x in [min(sweetness), sum(sweetness)/(K+1)]
and keep the largest feasible x. Each check is O(N), giving O(N log(sum)).
*/

class DivideChocolate {

    // Greedy feasibility: can we cut into >= K+1 pieces each with sweetness >= minTarget?
    private static boolean canSplit(int[] sweetness, int K, int minTarget) {
        int pieces = 0;          // completed pieces
        int running = 0;         // sweetness accumulated in current piece
        for (int s : sweetness) {
            running += s;        // add this chunk to the current piece
            if (running >= minTarget) { // current piece is "good enough"
                pieces++;        // close it off
                running = 0;     // start a fresh piece
            }
        }
        return pieces >= K + 1;  // need K+1 total pieces (me + K friends)
    }

    public static int maximizeSweetness(int[] sweetness, int K) {
        int lo = Integer.MAX_VALUE; // smallest single chunk = lower bound on min piece
        int sum = 0;                // total sweetness = upper bound (1 friend, 1 piece)
        for (int s : sweetness) {
            lo = Math.min(lo, s);
            sum += s;
        }
        int hi = sum / (K + 1);     // can't exceed the average piece size

        int best = lo;
        // Binary search for the largest target that is still splittable.
        while (lo <= hi) {
            int mid = lo + (hi - lo) / 2;
            if (canSplit(sweetness, K, mid)) {
                best = mid;         // mid works, try to do even better (larger min)
                lo = mid + 1;
            } else {
                hi = mid - 1;       // mid too greedy, lower the target
            }
        }
        return best;
    }

    public static void main(String[] args) {
        System.out.println(maximizeSweetness(new int[]{1,2,3,4,5,6,7,8,9}, 5)); // 6
        System.out.println(maximizeSweetness(new int[]{5,6,7,8,9,1,2,3,4}, 8)); // 1
        System.out.println(maximizeSweetness(new int[]{1,2,2,1,2,2,1,2,2}, 2)); // 5
    }
}

/* COMPLEXITY: Time O(N log(sum(sweetness))), Space O(1).
TIPS/GOTCHAS: "Maximize the minimum" => binary search the answer; on success move lo up.
Upper bound is sum/(K+1), not sum, which tightens the search. */
