/*
Problem 29: Can Place Flowers  [Arrays & Hashing | Easy]
LeetCode: 605 - https://leetcode.com/problems/can-place-flowers/

--- PROBLEM STATEMENT ---
You have a long flowerbed in which some plots are planted and some are not.
However, flowers cannot be planted in adjacent plots. Given an integer array
flowerbed containing 0's (empty) and 1's (planted), and an integer n, return true
if n new flowers can be planted in the flowerbed without violating the
no-adjacent-flowers rule, and false otherwise.

Constraints:
- 1 <= flowerbed.length <= 2 * 10^4
- flowerbed[i] is 0 or 1.
- There are no two adjacent flowers in the initial flowerbed.
- 0 <= n <= flowerbed.length

Example:
  Input:  flowerbed = [1,0,0,0,1], n = 1
  Output: true   (plant in index 2: [1,0,1,0,1])
  Input:  flowerbed = [1,0,0,0,1], n = 2
  Output: false

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
A naive idea is to try planting greedily but re-scan neighbors each time, or even
attempt every subset of empty plots and validate the whole bed. Subset enumeration
is exponential, which is clearly infeasible. Even a careful repeated-scan version
that re-walks the array after each placement is O(n^2). The point is we don't need
any of that complexity for a problem with simple local constraints.

--- OPTIMAL (how I'd explain it in an interview) ---
The key insight is greedy: walk left to right and plant a flower at the first plot
that is empty AND both neighbors are empty (treating off-array edges as empty).
Planting as early as possible never blocks a future valid spot, so greedy is
optimal. Each time I plant, I mark the slot and decrement n; I can early-exit once
n <= 0. This is a single O(n) pass with O(1) extra space.
*/

class CanPlaceFlowers {
    public boolean canPlaceFlowers(int[] flowerbed, int n) {
        // Early-out: nothing to plant.
        if (n <= 0) return true;

        int len = flowerbed.length;
        for (int i = 0; i < len; i++) {
            // Consider planting only on an empty plot.
            if (flowerbed[i] == 0) {
                // Left neighbor empty? Edge (i==0) counts as empty.
                boolean leftEmpty = (i == 0) || (flowerbed[i - 1] == 0);
                // Right neighbor empty? Edge (i==len-1) counts as empty.
                boolean rightEmpty = (i == len - 1) || (flowerbed[i + 1] == 0);

                if (leftEmpty && rightEmpty) {
                    flowerbed[i] = 1; // plant greedily at the earliest valid slot
                    n--;              // one fewer flower to place
                    if (n == 0) return true; // placed everything we needed
                }
            }
        }
        // Reached the end; succeeded only if we placed all n flowers.
        return n <= 0;
    }

    public static void main(String[] args) {
        CanPlaceFlowers sol = new CanPlaceFlowers();
        System.out.println(sol.canPlaceFlowers(new int[]{1,0,0,0,1}, 1)); // true
        System.out.println(sol.canPlaceFlowers(new int[]{1,0,0,0,1}, 2)); // false
    }
}

/* COMPLEXITY: Time O(n), Space O(1).
   TIPS/GOTCHAS: Treat the array boundaries as empty neighbors; mutating the array as you plant
   keeps adjacency checks correct without extra bookkeeping. */
