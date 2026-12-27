/*
Problem 72: Array Transformation  [Arrays & Hashing | Easy]
LeetCode: 1243 - https://leetcode.com/problems/array-transformation/
LOCKED (LeetCode Premium): statement reconstructed from public sources.

--- PROBLEM STATEMENT ---
Given an initial array arr, every day you produce a new array from the previous day's
array. On day i you apply these rules SIMULTANEOUSLY to the day-(i-1) array to get day i:
  - If an element is SMALLER than both its left and right neighbors, it is incremented by 1.
  - If an element is BIGGER than both its left and right neighbors, it is decremented by 1.
  - The first and last elements never change (they have only one neighbor).
All changes within a single day are based on the previous day's values (applied at once).
Once a day produces no changes, the array is stable; return that final array.

Constraints:
  - 1 <= arr.length <= 100
  - 1 <= arr[i] <= 100

Example:
  Input:  arr = [6,2,3,4]
  Output: [6,3,3,4]
  Explanation: Day 1 turns [6,2,3,4] into [6,3,3,4] (the 2 is a local min, +1).
               No further changes are possible, so [6,3,3,4] is returned.
  (Also: [1,6,3,4,3,5] -> [1,4,4,4,4,5].)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
This is a direct simulation. Each "day", look at every interior element and compare it to
its two neighbors FROM THE PREVIOUS DAY's snapshot, deciding +1 / -1 / unchanged. Apply all
those changes at once to form the new array, and repeat day after day until a day produces
zero changes. The key correctness detail is using a fresh copy of the prior array for the
comparisons so updates don't cascade within the same day.

--- OPTIMAL (how I'd explain it in an interview) ---
For the given tiny constraints (length and values <= 100), simulation IS the intended
solution; there's no asymptotically clever trick that helps materially. The only real
"optimization" is doing it cleanly: snapshot the previous array, compute the next array in
one pass comparing against the snapshot, and stop as soon as a pass changes nothing. Values
are bounded so it converges quickly. Time is O(n * D) where D is the number of days until
stable (bounded by the value range), space O(n) for the snapshot.
*/

import java.util.Arrays;
import java.util.List;
import java.util.ArrayList;

class ArrayTransformation {

    public List<Integer> transformArray(int[] arr) {
        boolean changed = true;
        while (changed) {
            changed = false;
            // Snapshot the previous day's values; all comparisons use this snapshot
            // so updates within a single day don't influence each other.
            int[] prev = arr.clone();

            // Only interior elements (1 .. n-2) can change; endpoints are fixed.
            for (int i = 1; i < prev.length - 1; i++) {
                if (prev[i] < prev[i - 1] && prev[i] < prev[i + 1]) {
                    arr[i] = prev[i] + 1; // Local minimum -> increment.
                    changed = true;
                } else if (prev[i] > prev[i - 1] && prev[i] > prev[i + 1]) {
                    arr[i] = prev[i] - 1; // Local maximum -> decrement.
                    changed = true;
                }
                // Otherwise unchanged (arr[i] already equals prev[i]).
            }
        }

        // Convert to the List<Integer> return type expected by the problem.
        List<Integer> result = new ArrayList<>(arr.length);
        for (int v : arr) result.add(v);
        return result;
    }

    public static void main(String[] args) {
        ArrayTransformation sol = new ArrayTransformation();
        System.out.println(sol.transformArray(new int[]{6, 2, 3, 4}));        // [6, 3, 3, 4]
        System.out.println(sol.transformArray(new int[]{1, 6, 3, 4, 3, 5})); // [1, 4, 4, 4, 4, 5]
    }
}

/* COMPLEXITY: Time O(n * D) where D = days until stable (bounded by value range), Space O(n).
   TIPS/GOTCHAS: Apply all updates from a SNAPSHOT of the prior array, never in place mid-pass;
   endpoints never change. Premium/locked problem - statement reconstructed from public sources. */
