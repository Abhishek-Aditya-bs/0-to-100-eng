/*
Problem 03: Maximum Frequency Stack  [Stack | Hard]
LeetCode: 895 - https://leetcode.com/problems/maximum-frequency-stack/

--- PROBLEM STATEMENT ---
Design a stack-like data structure to push elements and pop the most frequent element.
Implement FreqStack:
  push(val)  - pushes an integer val onto the top of the stack.
  pop()      - removes and returns the most frequent element in the stack.
               If there is a tie for most frequent, the element closest to the top
               (most recently pushed among the tied) is removed and returned.
Constraints: 0 <= val <= 10^9. At most 2*10^4 calls; pop only on non-empty stack.

Example:
  push(5); push(7); push(5); push(7); push(4); push(5);
  pop() -> 5   (freq of 5 is 3, the max)
  pop() -> 7   (5 and 7 now both have freq 2; 7 is closer to the top)
  pop() -> 5   (5 freq 2 vs 4 freq 1)
  pop() -> 4

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Keep the raw push order in a list and a frequency map. On pop, scan the frequency map to find
the maximum frequency, then scan the list from the top down to find the most recent element
having that frequency, remove it, and decrement its count. Each pop is O(n) for the scans.
With up to 2*10^4 operations this is fine for correctness but the repeated scanning is wasteful.

--- OPTIMAL (how I'd explain it in an interview) ---
The key insight: bucket elements by their current frequency. Keep freq[val] = how many copies
of val are live, and group[f] = a stack of values that have *reached* frequency f. On push, bump
freq[val] to f and push val onto group[f], updating maxFreq. On pop, take from group[maxFreq]
(its top is the most recently pushed among the tied), decrement that value's freq, and drop
maxFreq if its bucket is now empty. Because pushing to group[f] preserves insertion order,
the tie-break "closest to the top" falls out naturally. All operations are O(1).
*/

import java.util.Map;
import java.util.HashMap;
import java.util.Deque;
import java.util.ArrayDeque;

class MaximumFrequencyStack {

    private final Map<Integer, Integer> freq;          // val -> current live count
    private final Map<Integer, Deque<Integer>> group;  // frequency -> stack of vals at that freq
    private int maxFreq;

    public MaximumFrequencyStack() {
        freq = new HashMap<>();
        group = new HashMap<>();
        maxFreq = 0;
    }

    public void push(int val) {
        int f = freq.getOrDefault(val, 0) + 1; // its new frequency
        freq.put(val, f);
        maxFreq = Math.max(maxFreq, f);
        // Append to the bucket for frequency f; top of this stack = most recent.
        group.computeIfAbsent(f, k -> new ArrayDeque<>()).push(val);
    }

    public int pop() {
        Deque<Integer> bucket = group.get(maxFreq);
        int val = bucket.pop();             // most recently pushed among current-max-freq vals
        freq.put(val, freq.get(val) - 1);   // it now has one fewer copy
        if (bucket.isEmpty()) maxFreq--;    // no element reaches old maxFreq anymore
        return val;
    }

    public static void main(String[] args) {
        MaximumFrequencyStack fs = new MaximumFrequencyStack();
        int[] pushes = {5, 7, 5, 7, 4, 5};
        for (int v : pushes) fs.push(v);
        System.out.println(fs.pop()); // 5
        System.out.println(fs.pop()); // 7
        System.out.println(fs.pop()); // 5
        System.out.println(fs.pop()); // 4
    }
}

/* COMPLEXITY: push O(1), pop O(1); Space O(n).
   TIPS/GOTCHAS: A value sits in multiple buckets (one per frequency level it passed through);
   that redundancy is what makes the tie-break work without re-sorting. Decrement maxFreq only
   when the current bucket empties. */
