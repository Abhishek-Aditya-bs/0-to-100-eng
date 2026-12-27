/*
Problem 08: Furthest Building You Can Reach  [Heap / Priority Queue | Medium]
LeetCode: 1642 - https://leetcode.com/problems/furthest-building-you-can-reach/

--- PROBLEM STATEMENT ---
You are given an integer array heights (building heights), and integers bricks and ladders. You start
at building 0 and move to the next building each step. Moving from building i to i+1:
  - if heights[i+1] <= heights[i], no resource is needed.
  - if heights[i+1] > heights[i], you need either (heights[i+1] - heights[i]) bricks OR one ladder.
A ladder covers any single gap regardless of size; bricks are consumed equal to the height difference.
Return the FURTHEST building index (0-indexed) you can reach using the resources optimally.
Constraints: 1 <= heights.length <= 10^5; 1 <= heights[i] <= 10^6; 0 <= bricks <= 10^9; 0 <= ladders <= heights.length.
Example:
  Input:  heights = [4,2,7,6,9,14,12], bricks = 5, ladders = 1
  Output: 4
  Explanation: gaps going up: 4->7 (+3 bricks), 7->9 (+2 bricks)=5 used, then 9->14 (+5) needs the
  ladder. Reaching index 4. Index 5 would need more than we have. So furthest is 4.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Try every assignment of the limited ladders to some subset of the upward gaps and cover the rest with
bricks, checking how far you can go. The number of gap subsets to place ladders on is combinatorial,
so this is exponential. Even a "for each building, decide ladder vs brick" recursive search blows up
without memoization. We need a greedy/heap insight.

--- OPTIMAL (how I'd explain it in an interview) ---
Ladders are best spent on the LARGEST climbs (a ladder saves the most bricks there). Walk the buildings;
for each upward gap, tentatively use a ladder by pushing the gap into a MIN-heap of "ladders in use".
If the heap holds more gaps than we have ladders, pop the SMALLEST gap from it and pay for that one with
bricks instead (freeing a ladder for the bigger gap). If we ever run out of bricks (bricks < 0), the
previous building is the furthest reachable. This greedily reserves ladders for the biggest jumps:
O(n log L) time.
*/

import java.util.PriorityQueue;

class FurthestBuildingYouCanReach {
    public int furthestBuilding(int[] heights, int bricks, int ladders) {
        // Min-heap of the gaps currently being covered by ladders (smallest on top to demote first).
        PriorityQueue<Integer> ladderGaps = new PriorityQueue<>();

        for (int i = 0; i < heights.length - 1; i++) {
            int diff = heights[i + 1] - heights[i];
            if (diff <= 0) continue;                 // going down or flat: free move

            ladderGaps.offer(diff);                  // optimistically cover this gap with a ladder
            if (ladderGaps.size() > ladders) {
                // More ladder-covered gaps than ladders: pay for the smallest such gap with bricks.
                bricks -= ladderGaps.poll();
                if (bricks < 0) return i;            // can't afford it -> furthest reachable is i
            }
        }
        return heights.length - 1;                   // resources sufficed to reach the last building
    }

    public static void main(String[] args) {
        FurthestBuildingYouCanReach sol = new FurthestBuildingYouCanReach();
        System.out.println(sol.furthestBuilding(new int[]{4,2,7,6,9,14,12}, 5, 1));         // 4
        System.out.println(sol.furthestBuilding(new int[]{4,12,2,7,3,18,20,3,19}, 10, 2));  // 7
    }
}

/* COMPLEXITY: Time O(n log L) (L = ladders), Space O(L).
   TIPS/GOTCHAS: Reserve ladders for the LARGEST climbs; demote the smallest ladder-gap to bricks.
   Return the current index (not index+1) the moment bricks go negative. Down/flat moves are free. */
