/*
Problem 21: Maximum Total Importance of Roads  [Greedy | Medium]
LeetCode: 2285 - https://leetcode.com/problems/maximum-total-importance-of-roads/

--- PROBLEM STATEMENT ---
You are given an integer n denoting the number of cities (numbered 0..n-1) and a 2D array
roads where roads[i] = [a, b] is a bidirectional road between cities a and b.
Assign each city a distinct integer value from 1..n (each value used exactly once). The
importance of a road = sum of the values of its two endpoint cities. Return the maximum
total importance over all roads after assigning values optimally.

Constraints: 2 <= n <= 5*10^4; 1 <= roads.length <= 5*10^4; a != b; no duplicate roads.

Example:
  Input:  n = 5, roads = [[0,1],[1,2],[2,3],[0,2],[1,3],[2,4]]
  Output: 43   (optimal assignment values = [2,4,5,3,1])

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The naive idea is to try every permutation of assigning values 1..n to the cities, compute
the total importance for each, and keep the maximum. There are n! permutations, so this is
O(n! * E) time which is utterly infeasible for n up to 50,000. It only works for toy inputs.

--- OPTIMAL (how I'd explain it in an interview) ---
Each city's value gets added once per road touching it, so a city contributes value * degree
to the total. Therefore total = sum over cities of value[city] * degree[city]. To maximize a
sum of products of two sequences (values 1..n and degrees), by the rearrangement inequality we
pair the largest value with the largest degree. So: compute degree of each city, sort cities by
degree, then assign value 1 to the smallest-degree city up to value n to the largest-degree one.
This is O(E + n log n) time.
*/

import java.util.Arrays;

class MaximumTotalImportanceOfRoads {
    public long maximumImportance(int n, int[][] roads) {
        long[] degree = new long[n];                 // degree[i] = how many roads touch city i
        for (int[] r : roads) {                      // count degrees
            degree[r[0]]++;
            degree[r[1]]++;
        }
        Arrays.sort(degree);                         // ascending degrees; index 0 = least connected
        long total = 0;
        // Assign value (i+1) to the city at sorted position i -> highest degree gets value n.
        for (int i = 0; i < n; i++) {
            total += (long) (i + 1) * degree[i];     // contribution = value * degree
        }
        return total;
    }

    public static void main(String[] args) {
        MaximumTotalImportanceOfRoads s = new MaximumTotalImportanceOfRoads();
        System.out.println(s.maximumImportance(5,
                new int[][]{{0, 1}, {1, 2}, {2, 3}, {0, 2}, {1, 3}, {2, 4}})); // 43
        System.out.println(s.maximumImportance(5,
                new int[][]{{0, 3}, {2, 4}, {1, 3}}));                          // 20
    }
}

/* COMPLEXITY: Time O(E + n log n), Space O(n).
   TIPS/GOTCHAS: Use long to avoid overflow (n*degree can exceed int). Rearrangement inequality
   is the core insight: highest value goes to highest-degree city. */
