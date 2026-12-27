/*
Problem 08: Minimize Max Distance to Gas Station  [Binary Search | Hard]
LeetCode: 774 - https://leetcode.com/problems/minimize-max-distance-to-gas-station/
LOCKED (LeetCode Premium): statement reconstructed from public sources.

--- PROBLEM STATEMENT ---
You are given a sorted array stations of the positions of n gas stations on the x-axis, and
an integer k. Add exactly k NEW gas stations (placeable anywhere on the line, not necessarily
at integer positions). Let penalty() be the maximum distance between adjacent gas stations
after adding the k stations. Return the smallest possible value of penalty(). Answers within
1e-6 of the actual answer are accepted.
Constraints:
  10 <= stations.length <= 2000, 0 <= stations[i] <= 10^8, stations strictly increasing
  1 <= k <= 10^6
Example:
  Input: stations = [1,2,3,4,5,6,7,8,9,10], k = 9
  Output: 0.50000
  Explanation: placing 9 stations to halve each unit gap makes the max adjacent gap 0.5.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
A greedy/heap approach repeatedly inserts a station into the currently largest "effective"
gap, where a gap of length g split into m parts contributes g/m. Using a max-heap keyed on
the current per-segment distance and doing k insertions costs O(k log n). With k up to 10^6
that is large, and the float precision of repeatedly dividing makes it error-prone, so it is
the intuitive but inferior baseline.

--- OPTIMAL (how I'd explain it in an interview) ---
Binary search on the answer distance D (a real number). The feasibility check: for a target
max distance D, each original gap of length g needs floor(g / D) extra stations to break it
into pieces each <= D. Sum that requirement over all gaps; if the total is <= k, then D is
achievable. Smaller D needs more stations, so feasibility is monotonic. I search D in
[0, maxGap] and loop until the window is within 1e-6. Each check is O(n), giving
O(n * log(maxGap / eps)).
*/

class MinimizeMaxDistanceToGasStation {

    // Stations needed so that every gap is split into pieces each <= D.
    private static long stationsNeeded(int[] stations, double D) {
        long needed = 0;
        for (int i = 1; i < stations.length; i++) {
            double gap = stations[i] - stations[i - 1];
            // splitting gap into segments of length <= D needs floor(gap/D) cuts
            needed += (long) (gap / D);
        }
        return needed;
    }

    public static double minmaxGasDist(int[] stations, int k) {
        double lo = 0;
        double hi = 0;                       // hi starts at the largest original gap
        for (int i = 1; i < stations.length; i++) {
            hi = Math.max(hi, stations[i] - stations[i - 1]);
        }
        // Real-valued binary search until within tolerance.
        while (hi - lo > 1e-6) {
            double mid = lo + (hi - lo) / 2.0;
            if (stationsNeeded(stations, mid) <= k) {
                hi = mid;   // mid achievable with <= k stations; try smaller max distance
            } else {
                lo = mid;   // mid needs too many stations; allow a larger max distance
            }
        }
        return hi;
    }

    public static void main(String[] args) {
        int[] s = {1,2,3,4,5,6,7,8,9,10};
        System.out.printf("%.5f%n", minmaxGasDist(s, 9)); // 0.50000
        System.out.printf("%.5f%n", minmaxGasDist(new int[]{23,24,36,39,46,56,57,65,84,98}, 1)); // ~14.00000
    }
}

/* COMPLEXITY: Time O(n * log(maxGap / eps)), Space O(1).
TIPS/GOTCHAS: Real-valued search => loop on (hi-lo > 1e-6), not integer mid. floor(gap/D)
counts cuts a gap needs; smaller D requires MORE stations (monotone the usual way). */
