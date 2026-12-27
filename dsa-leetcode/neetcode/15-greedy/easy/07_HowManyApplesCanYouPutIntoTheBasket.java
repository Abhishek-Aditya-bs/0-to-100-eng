/*
Problem 07: How Many Apples Can You Put into the Basket  [Greedy | Easy]
LeetCode: 1196 - https://leetcode.com/problems/how-many-apples-can-you-put-into-the-basket/
LOCKED (LeetCode Premium): statement reconstructed from public sources.

--- PROBLEM STATEMENT ---
You have a basket that can carry at most 5000 units of total weight. Given an integer array
`weight` where weight[i] is the weight of the i-th apple, return the MAXIMUM number of apples
you can put into the basket without the total weight exceeding 5000.
Constraints: 1 <= weight.length <= 10^3, 1 <= weight[i] <= 10^3.
Example: Input weight = [100,200,150,1000] -> Output 4
(sum = 1450 <= 5000, so all four apples fit).
Example: Input weight = [900,950,800,1000,700,800] -> Output 5
(total 6 apples = 5150 > 5000; picking the 5 lightest stays within 5000).

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
To maximize the COUNT we could try all subsets and find the largest subset whose total
weight is <= 5000 — a knapsack-style search over 2^n subsets, exponential and infeasible
even at n = 1000. We don't actually care which apples, only how many, and since each apple
counts equally toward the count, this exponential search is throwing away free structure.

--- OPTIMAL (how I'd explain it in an interview) ---
Since every apple contributes exactly +1 to the count regardless of its weight, to fit the
most apples I should always prefer the lightest ones. So I sort the weights ascending and
greedily add apples from lightest upward, keeping a running sum, until adding the next would
exceed 5000. The number added is the answer. The exchange argument: replacing any chosen
heavy apple with a lighter unchosen one never reduces the feasible count. O(n log n) time.
*/

import java.util.Arrays;

class HowManyApplesCanYouPutIntoTheBasket {
    static final int CAPACITY = 5000;

    static int maxNumberOfApples(int[] weight) {
        Arrays.sort(weight);      // lightest first to maximize count
        int sum = 0, count = 0;
        for (int w : weight) {
            if (sum + w > CAPACITY) break; // can't add this (or any heavier) apple
            sum += w;
            count++;
        }
        return count;
    }

    public static void main(String[] args) {
        System.out.println(maxNumberOfApples(new int[]{100, 200, 150, 1000}));          // 4
        System.out.println(maxNumberOfApples(new int[]{900, 950, 800, 1000, 700, 800})); // 5
    }
}

/* COMPLEXITY: Time O(n log n) (sort), Space O(1) extra.
   TIPS/GOTCHAS: Maximizing COUNT (not value) means always take the lightest apples first;
   break as soon as the running sum would exceed the 5000 capacity. */
