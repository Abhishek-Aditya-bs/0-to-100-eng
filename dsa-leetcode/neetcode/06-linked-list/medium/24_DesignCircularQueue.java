/*
Problem 24: Design Circular Queue  [Linked List | Medium]
LeetCode: 622 - https://leetcode.com/problems/design-circular-queue/

--- PROBLEM STATEMENT ---
Design your implementation of a circular queue (ring buffer). The circular queue is
a FIFO data structure where the last position connects back to the first, reusing
free space left by dequeued elements. Implement MyCircularQueue(k):
  - enQueue(value): insert at the rear; return true if successful.
  - deQueue(): delete from the front; return true if successful.
  - Front(): get the front item, or -1 if empty.
  - Rear(): get the last item, or -1 if empty.
  - isEmpty(): whether the queue is empty.
  - isFull(): whether the queue is full.
Constraints: 1 <= k <= 1000; 0 <= value <= 1000; up to 3000 calls. O(1) per op.

Example:
  MyCircularQueue q = new MyCircularQueue(3);
  q.enQueue(1) -> true; q.enQueue(2) -> true; q.enQueue(3) -> true;
  q.enQueue(4) -> false (full); q.Rear() -> 3; q.isFull() -> true;
  q.deQueue() -> true; q.enQueue(4) -> true; q.Rear() -> 4

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Back the queue with a plain dynamic list/ArrayList: enQueue appends to the end and
deQueue removes index 0. enQueue is O(1) amortized but deQueue is O(n) because
removing the front shifts every remaining element. It "works" but violates the O(1)
per-operation expectation and wastes time on large or hot queues.

--- OPTIMAL (how I'd explain it in an interview) ---
Use a fixed-size array of capacity k as a ring buffer with a head index and a size
counter. The rear index is computed as (head + size) % capacity, so every operation
is pure arithmetic and stays O(1). enQueue writes at the rear slot and increments
size; deQueue advances head modulo capacity and decrements size. Tracking size
(rather than a separate tail flag) cleanly distinguishes empty from full.
*/

class DesignCircularQueue {

    // The class the problem asks us to implement.
    static class MyCircularQueue {
        private final int[] buf;   // ring buffer storage
        private final int cap;     // capacity
        private int head;          // index of the front element
        private int size;          // current number of elements

        public MyCircularQueue(int k) {
            cap = k;
            buf = new int[k];
            head = 0;
            size = 0;
        }

        public boolean enQueue(int value) {
            if (isFull()) return false;
            int rear = (head + size) % cap; // next free slot wraps around
            buf[rear] = value;
            size++;
            return true;
        }

        public boolean deQueue() {
            if (isEmpty()) return false;
            head = (head + 1) % cap;        // advance front, leaving slot reusable
            size--;
            return true;
        }

        public int Front() {
            return isEmpty() ? -1 : buf[head];
        }

        public int Rear() {
            if (isEmpty()) return -1;
            int rear = (head + size - 1) % cap; // last occupied slot
            return buf[rear];
        }

        public boolean isEmpty() { return size == 0; }

        public boolean isFull() { return size == cap; }
    }

    public static void main(String[] args) {
        MyCircularQueue q = new MyCircularQueue(3);
        System.out.println(q.enQueue(1)); // true
        System.out.println(q.enQueue(2)); // true
        System.out.println(q.enQueue(3)); // true
        System.out.println(q.enQueue(4)); // false (full)
        System.out.println(q.Rear());     // 3
        System.out.println(q.isFull());   // true
        System.out.println(q.deQueue());  // true
        System.out.println(q.enQueue(4)); // true
        System.out.println(q.Rear());     // 4
        System.out.println(q.Front());    // 2
    }
}

/* COMPLEXITY: Time O(1) per operation, Space O(k) for the buffer.
   TIPS/GOTCHAS: Track size to disambiguate empty vs full instead of a "is full"
   boolean with coinciding head/tail. Rear = (head + size - 1) % cap, not head+size. */
