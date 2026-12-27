/*
Problem 14: Zigzag Iterator  [Arrays & Hashing | Medium]
LeetCode: 281 - https://leetcode.com/problems/zigzag-iterator/
LOCKED (LeetCode Premium): statement reconstructed from public sources.

--- PROBLEM STATEMENT ---
Given two 1D vectors, implement an iterator that returns their elements alternately.
Implement ZigzagIterator:
  - ZigzagIterator(List<Integer> v1, List<Integer> v2): initializes with the two vectors.
  - boolean hasNext(): returns true if more elements remain.
  - int next(): returns the next element in zigzag (alternating) order.
Follow-up: what if you are given k vectors? The solution should generalize so that "zigzag"
cycles through all non-empty lists round-robin.

Constraints:
  Lists may have different lengths; either may be empty. Standard iterator contract.

Example:
  v1 = [1,2], v2 = [3,4,5,6]
  Calling next() repeatedly yields: 1, 3, 2, 4, 5, 6
  (Once v1 is exhausted, the remaining elements of v2 come out in order.)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The naive approach pre-merges everything: walk both lists index by index, appending v1[i] then v2[i]
into one big result list up front, then just iterate over that. It works and is simple, but it uses
O(total) extra memory eagerly and does not generalize cleanly to k vectors or to a streaming source
where you want elements lazily on demand.

--- OPTIMAL (how I'd explain it in an interview) ---
Use a queue of iterators (one per input vector), which naturally handles the k-vector follow-up.
On next(), poll the iterator at the front of the queue, take one element from it, and if that iterator
still has elements, push it to the back of the queue; this gives round-robin alternation. hasNext()
is simply "queue not empty". Empty vectors are skipped at construction. Everything is O(1) per call
and uses only O(k) extra space for the iterator handles.
*/

import java.util.*;

class ZigzagIterator {

    private final Queue<Iterator<Integer>> queue = new LinkedList<>();

    @SafeVarargs
    ZigzagIterator(List<Integer>... vectors) {
        // Enqueue one iterator per non-empty vector (generalizes to k lists).
        for (List<Integer> v : vectors) {
            if (v != null && !v.isEmpty()) queue.offer(v.iterator());
        }
    }

    boolean hasNext() {
        return !queue.isEmpty();
    }

    int next() {
        if (!hasNext()) throw new NoSuchElementException();
        Iterator<Integer> it = queue.poll(); // take the front iterator
        int val = it.next();                  // consume one element
        if (it.hasNext()) queue.offer(it);    // if more remain, requeue at the back (round-robin)
        return val;
    }

    public static void main(String[] args) {
        List<Integer> v1 = Arrays.asList(1, 2);
        List<Integer> v2 = Arrays.asList(3, 4, 5, 6);
        ZigzagIterator zz = new ZigzagIterator(v1, v2);
        List<Integer> out = new ArrayList<>();
        while (zz.hasNext()) out.add(zz.next());
        System.out.println(out); // [1, 3, 2, 4, 5, 6]
    }
}

/* COMPLEXITY: next()/hasNext() O(1); space O(k) for k iterator handles. TIPS/GOTCHAS: skip empty
   vectors at construction so the queue never holds an exhausted iterator; the queue-of-iterators
   design answers the k-vector follow-up for free. */
