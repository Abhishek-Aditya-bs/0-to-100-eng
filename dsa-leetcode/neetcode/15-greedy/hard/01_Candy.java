/*
Problem 01: Candy  [Greedy | Hard]
LeetCode: 135 - https://leetcode.com/problems/candy/

--- PROBLEM STATEMENT ---
There are n children standing in a line, each with a rating value given in
the array ratings. You distribute candies to the children with two rules:
  1) Each child must have at least 1 candy.
  2) Children with a higher rating than an adjacent neighbor must get more
     candies than that neighbor.
Return the MINIMUM number of candies you must give to satisfy the rules.

Constraints: 1 <= n <= 2*10^4 ; 0 <= ratings[i] <= 2*10^4.

Example:
  Input:  ratings = [1,0,2]
  Output: 5        (give [2,1,2] -> 2+1+2 = 5)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Start everyone at 1 candy, then repeatedly sweep the array: whenever a child
has a higher rating than a neighbor but not more candies, bump that child's
count to neighbor+1. Keep sweeping until a full pass makes no change. Each pass
is O(n) and we may need up to O(n) passes for a long monotonic ramp, giving
O(n^2) time and O(n) space. Correct but too slow for n=2*10^4 worst cases.

--- OPTIMAL (how I'd explain it in an interview) ---
Each child's candy is driven independently by the left side and the right side,
so do two greedy passes. Left-to-right: if ratings[i] > ratings[i-1], set
candy[i] = candy[i-1]+1, satisfying all "rising from the left" constraints.
Right-to-left: if ratings[i] > ratings[i+1], set candy[i] = max(candy[i],
candy[i+1]+1). Taking the max guarantees both neighbor constraints hold at once
while keeping each value as small as possible. Sum the array. O(n) time, O(n)
space. (Can be reduced to O(1) extra space with a slope-counting trick.)
*/

class Candy {
    public int candy(int[] ratings) {
        int n = ratings.length;
        int[] candies = new int[n];
        // Rule 1: everyone gets at least 1 candy.
        java.util.Arrays.fill(candies, 1);

        // Left-to-right pass: satisfy "higher than left neighbor" constraints.
        for (int i = 1; i < n; i++) {
            if (ratings[i] > ratings[i - 1]) {
                candies[i] = candies[i - 1] + 1;
            }
        }

        // Right-to-left pass: satisfy "higher than right neighbor"; keep max
        // so the previously-set left constraint is not violated.
        for (int i = n - 2; i >= 0; i--) {
            if (ratings[i] > ratings[i + 1]) {
                candies[i] = Math.max(candies[i], candies[i + 1] + 1);
            }
        }

        // Sum gives the minimal total.
        int total = 0;
        for (int c : candies) total += c;
        return total;
    }

    public static void main(String[] args) {
        Candy s = new Candy();
        System.out.println(s.candy(new int[]{1, 0, 2}));     // 5
        System.out.println(s.candy(new int[]{1, 2, 2}));     // 4 ([1,2,1])
    }
}

/* COMPLEXITY: Time O(n), Space O(n) (O(1) extra possible via slope counting).
   TIPS/GOTCHAS: The max() in the right pass is essential—without it the second
   pass would overwrite valid left-pass values and break the left constraint. */
