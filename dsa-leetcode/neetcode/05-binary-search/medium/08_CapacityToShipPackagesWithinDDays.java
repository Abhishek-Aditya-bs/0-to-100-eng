/*
Problem 08: Capacity to Ship Packages Within D Days  [Binary Search | Medium]
LeetCode: 1011 - https://leetcode.com/problems/capacity-to-ship-packages-within-d-days/

--- PROBLEM STATEMENT ---
A conveyor belt has packages that must be shipped within days days. The i-th package has
weight weights[i]. Each day the ship loads packages in the given ORDER (no reordering)
without exceeding its weight capacity. Return the least weight capacity of the ship that
lets all packages ship within days days.
Constraints: 1 <= days <= weights.length <= 5*10^4 ; 1 <= weights[i] <= 500.
Example:
  Input:  weights = [1,2,3,4,5,6,7,8,9,10], days = 5
  Output: 15

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Try every capacity from max(weights) up to sum(weights). For each capacity, greedily pack
packages day by day and count how many days are needed; return the first capacity that fits
in <= days. The range of capacities can be huge (sum up to 2.5*10^7), so this is far too slow.

--- OPTIMAL (how I'd explain it in an interview) ---
Days-needed is monotonic in capacity: more capacity never needs more days. Binary search the
capacity over [max(weights), sum(weights)] (lower bound = largest single package since it must
fit; upper bound = ship everything in one day). For a candidate capacity, greedily simulate
days; if it finishes within days it's feasible so shrink (hi = mid), else grow (lo = mid+1).
Converges to the minimum capacity in O(n log(sum)) time, O(1) space.
*/

class CapacityToShipPackagesWithinDDays {

    public int shipWithinDays(int[] weights, int days) {
        int lo = 0, hi = 0;
        for (int w : weights) { lo = Math.max(lo, w); hi += w; } // [max single, total]
        while (lo < hi) {
            int mid = lo + (hi - lo) / 2;
            if (daysNeeded(weights, mid) <= days) hi = mid; // feasible -> try smaller capacity
            else lo = mid + 1;                               // too small -> need more capacity
        }
        return lo;
    }

    // Greedily count days to ship all packages with the given per-day capacity.
    private int daysNeeded(int[] weights, int cap) {
        int days = 1, load = 0;
        for (int w : weights) {
            if (load + w > cap) { days++; load = 0; } // start a new day
            load += w;
        }
        return days;
    }

    public static void main(String[] args) {
        CapacityToShipPackagesWithinDDays s = new CapacityToShipPackagesWithinDDays();
        System.out.println(s.shipWithinDays(new int[]{1, 2, 3, 4, 5, 6, 7, 8, 9, 10}, 5)); // 15
        System.out.println(s.shipWithinDays(new int[]{3, 2, 2, 4, 1, 4}, 3));               // 6
    }
}

/* COMPLEXITY: Time O(n log(sum-max)), Space O(1).
   TIPS/GOTCHAS: Lower bound MUST be max(weights) (a package can't be split); packages ship
   in fixed order so the simulation is a simple greedy, not a bin-packing optimization. */
