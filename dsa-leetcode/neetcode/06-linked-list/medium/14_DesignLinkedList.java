/*
Problem 14: Design Linked List  [Linked List | Medium]
LeetCode: 707 - https://leetcode.com/problems/design-linked-list/

--- PROBLEM STATEMENT ---
Design your own implementation of a linked list (singly or doubly). Implement the MyLinkedList
class with:
  - MyLinkedList(): initialize the object.
  - int get(int index): return the value of the index-th node (0-indexed), or -1 if invalid.
  - void addAtHead(int val): add a node of value val before the first element.
  - void addAtTail(int val): append a node of value val at the end.
  - void addAtIndex(int index, int val): insert before the index-th node. If index == size,
    append at tail. If index > size, do nothing.
  - void deleteAtIndex(int index): delete the index-th node if the index is valid.
Constraints: 0 <= index, val <= 1000; at most 2000 calls across all methods.

Example:
  MyLinkedList ll = new MyLinkedList();
  ll.addAtHead(1); ll.addAtTail(3); ll.addAtIndex(1,2); // list is now 1->2->3
  ll.get(1);            // returns 2
  ll.deleteAtIndex(1);  // list becomes 1->3
  ll.get(1);            // returns 3

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
You could back the structure with an ArrayList and translate every API call to list ops.
get/addAtIndex/deleteAtIndex become O(1)/O(n)/O(n) due to array shifting, addAtHead is O(n).
It works but defeats the point of "designing a linked list" and shifts elements on every edit.

--- OPTIMAL (how I'd explain it in an interview) ---
Implement a genuine doubly linked list with sentinel head and tail nodes plus a size counter.
Sentinels remove all null/edge-case branching for insert/delete at the ends. For an index in
the back half, traverse from the tail to halve average traversal cost. Each op is O(1) for the
pointer surgery plus O(min(index, size-index)) to reach the position. Space is O(n).
*/

class DesignLinkedList {

    // Doubly linked node
    private static class DNode {
        int val;
        DNode prev, next;
        DNode(int val) { this.val = val; }
    }

    // Sentinel head and tail bracket all real nodes
    private final DNode head, tail;
    private int size;

    public DesignLinkedList() {
        head = new DNode(0);
        tail = new DNode(0);
        head.next = tail;
        tail.prev = head;
        size = 0;
    }

    public int get(int index) {
        if (index < 0 || index >= size) return -1;
        return nodeAt(index).val;
    }

    public void addAtHead(int val) { insertAfter(head, val); }

    public void addAtTail(int val) { insertAfter(tail.prev, val); }

    public void addAtIndex(int index, int val) {
        if (index > size || index < 0) return;       // index > size: do nothing
        if (index == size) { addAtTail(val); return; } // append allowed at index == size
        // Insert before the node currently at 'index' => after that node's prev
        insertAfter(nodeAt(index).prev, val);
    }

    public void deleteAtIndex(int index) {
        if (index < 0 || index >= size) return;
        DNode target = nodeAt(index);
        target.prev.next = target.next; // unlink
        target.next.prev = target.prev;
        size--;
    }

    // ---- private helpers ----

    // Return the real node at logical position index (0-indexed); traverse from nearer end.
    private DNode nodeAt(int index) {
        DNode cur;
        if (index < size - index) {            // closer to the front
            cur = head.next;
            for (int i = 0; i < index; i++) cur = cur.next;
        } else {                               // closer to the back
            cur = tail.prev;
            for (int i = 0; i < size - 1 - index; i++) cur = cur.prev;
        }
        return cur;
    }

    // Insert a new node with 'val' directly after node 'pre'.
    private void insertAfter(DNode pre, int val) {
        DNode node = new DNode(val);
        node.prev = pre;
        node.next = pre.next;
        pre.next.prev = node;
        pre.next = node;
        size++;
    }

    public static void main(String[] args) {
        DesignLinkedList ll = new DesignLinkedList();
        ll.addAtHead(1);
        ll.addAtTail(3);
        ll.addAtIndex(1, 2);          // list: 1 -> 2 -> 3
        System.out.println(ll.get(1)); // 2
        ll.deleteAtIndex(1);          // list: 1 -> 3
        System.out.println(ll.get(1)); // 3
        System.out.println(ll.get(5)); // -1 (out of range)
    }
}

/* COMPLEXITY: get/addAtIndex/deleteAtIndex O(min(i, n-i)); addAtHead/addAtTail O(1). Space O(n).
   TIPS/GOTCHAS: Sentinel head/tail eliminate null checks. addAtIndex must allow index == size
   (append) but ignore index > size. Keep the size counter exactly in sync with every mutation. */
