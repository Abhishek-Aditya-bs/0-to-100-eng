/*
Problem 20: Flatten Nested List Iterator  [Stack | Medium]
LeetCode: 341 - https://leetcode.com/problems/flatten-nested-list-iterator/

--- PROBLEM STATEMENT ---
You are given a nested list of integers nestedList. Each element is either an integer or a
list whose elements may themselves be integers or further nested lists. Implement an
iterator (class NestedIterator) to flatten it, exposing:
  - NestedIterator(List<NestedInteger> nestedList): constructor.
  - int next(): return the next integer in the flattened order.
  - boolean hasNext(): return true if there are remaining integers.
The NestedInteger interface provides: isInteger(), getInteger(), getList().
Constraints: 1 <= nesting depth <= 1000; total integers in range [0, 1000]; values fit in int.

Example:
  Input:  nestedList = [[1,1],2,[1,1]]
  Output (by repeated next()): 1, 1, 2, 1, 1
  ( hasNext() returns true until all five integers are consumed. )

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The simplest approach eagerly flattens the whole structure in the constructor: recursively
walk the entire nested list and copy every integer into a plain list (or queue), then
next()/hasNext() just read sequentially. This is O(N) time up front and O(N) space to hold
all integers, where N is the total integer count. It is correct and simple, but it does all
the work before the first next(), wasting effort if the caller stops early, and it
materializes the full flattened sequence in memory.

--- OPTIMAL (how I'd explain it in an interview) ---
Use a stack to flatten LAZILY. Push the top-level elements onto a stack in reverse order so
the first element ends up on top. In hasNext(), peek the top: if it is a list, pop it and
push its children in reverse so the list's first child becomes the new top; repeat until
the top is an integer (or the stack empties). This "make-top-an-integer" normalization runs
inside hasNext(); next() then just pops and returns that integer. Each element is pushed and
popped at most once, so total work is O(N) amortized across all calls, with stack space
proportional to the current nesting depth. Time O(N) total, space O(D) per active path.
*/

import java.util.List;
import java.util.ArrayList;
import java.util.Deque;
import java.util.ArrayDeque;
import java.util.Iterator;

// ---- Provided interface (defined here so the file compiles standalone) ----
interface NestedInteger {
    boolean isInteger();        // true if this holds a single integer
    Integer getInteger();       // the integer if isInteger() == true, else null
    List<NestedInteger> getList(); // the nested list if isInteger() == false
}

class FlattenNestedListIterator {

    // The actual solution class required by the problem.
    static class NestedIterator implements Iterator<Integer> {
        // Stack holding not-yet-consumed NestedInteger elements; top is processed next.
        private final Deque<NestedInteger> stack = new ArrayDeque<>();

        public NestedIterator(List<NestedInteger> nestedList) {
            pushReversed(nestedList); // seed the stack so first element is on top
        }

        @Override
        public Integer next() {
            // hasNext() guarantees the top is an integer; pop and return it.
            return stack.pop().getInteger();
        }

        @Override
        public boolean hasNext() {
            // Normalize: keep unpacking lists until the top is an integer or stack is empty.
            while (!stack.isEmpty()) {
                NestedInteger top = stack.peek();
                if (top.isInteger()) return true;       // top ready to be returned by next()
                stack.pop();                            // it's a list -> expand it
                pushReversed(top.getList());            // children, first becomes new top
            }
            return false;
        }

        // Push elements in reverse so list order is preserved when popping (LIFO).
        private void pushReversed(List<NestedInteger> list) {
            for (int i = list.size() - 1; i >= 0; i--) {
                stack.push(list.get(i));
            }
        }
    }

    // ---- Minimal concrete NestedInteger for the demo/main ----
    static class Leaf implements NestedInteger {
        private final Integer value;                  // non-null => integer
        private final List<NestedInteger> list;       // non-null => list
        Leaf(int v) { this.value = v; this.list = null; }
        Leaf(List<NestedInteger> l) { this.value = null; this.list = l; }
        public boolean isInteger() { return value != null; }
        public Integer getInteger() { return value; }
        public List<NestedInteger> getList() { return list; }
    }

    static List<NestedInteger> listOf(NestedInteger... items) {
        List<NestedInteger> l = new ArrayList<>();
        for (NestedInteger n : items) l.add(n);
        return l;
    }

    public static void main(String[] args) {
        // Build [[1,1],2,[1,1]]
        List<NestedInteger> input = listOf(
                new Leaf(listOf(new Leaf(1), new Leaf(1))),
                new Leaf(2),
                new Leaf(listOf(new Leaf(1), new Leaf(1)))
        );

        NestedIterator it = new NestedIterator(input);
        StringBuilder out = new StringBuilder();
        while (it.hasNext()) out.append(it.next()).append(' ');
        System.out.println(out.toString().trim()); // 1 1 2 1 1
    }
}

/* COMPLEXITY: Time O(N) total amortized over all calls (N = total integers), Space O(D)
   for the stack where D is current nesting depth.
   TIPS/GOTCHAS: Do the list-unpacking inside hasNext(), not the constructor, to stay lazy.
   Push children in REVERSE so the flattened order matches the original left-to-right order. */
