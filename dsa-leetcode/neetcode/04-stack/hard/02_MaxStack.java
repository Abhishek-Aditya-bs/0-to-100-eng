/*
Problem 02: Max Stack  [Stack | Hard]
LeetCode: 716 - https://leetcode.com/problems/max-stack/
LOCKED (LeetCode Premium): statement reconstructed from public sources.

--- PROBLEM STATEMENT ---
Design a max stack data structure that supports the stack operations plus retrieving and
removing the maximum element. Implement MaxStack:
  push(x)      - push x onto the stack.
  pop()        - remove and return the element on top of the stack.
  top()        - get the element on top of the stack.
  peekMax()    - get the maximum element in the stack.
  popMax()     - get the maximum element and remove it. If there is more than one maximum,
                 only remove the top-most (most recently pushed) one.
Constraints: -10^7 <= x <= 10^7. At most 10^4 calls. pop/top/peekMax/popMax are only
called on a non-empty stack.

Example:
  push(5); push(1); push(5);
  top()     -> 5
  popMax()  -> 5   (removes the top-most 5; stack is now [5,1])
  top()     -> 1
  peekMax() -> 5
  pop()     -> 1
  top()     -> 5

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Keep a single array/list acting as the stack. push/pop/top are O(1). For peekMax scan the
whole list for the maximum, O(n). For popMax scan to find the index of the top-most maximum
and remove it, which costs O(n) for the scan plus O(n) to shift elements. So peekMax and
popMax are O(n) each. Simple and acceptable for small inputs, but popMax is the bottleneck.

--- OPTIMAL (how I'd explain it in an interview) ---
Use a balanced BST (TreeMap) keyed by value mapping to a list of node references, plus a
doubly linked list representing stack order. Each push creates a node appended to the list
and registered in the TreeMap. top() reads the list tail. popMax() asks the TreeMap for the
largest value, takes the last node in that value's bucket (most recent), and unlinks it from
the doubly linked list in O(1), giving O(log n) per max operation. This achieves O(log n)
push/pop/popMax/peekMax and O(1) top.
*/

import java.util.TreeMap;
import java.util.ArrayList;
import java.util.List;

class MaxStack {

    // Doubly linked list node = one stack element.
    private static class Node {
        int val;
        Node prev, next;
        Node(int val) { this.val = val; }
    }

    private final Node head; // sentinel head
    private final Node tail; // sentinel tail (top of stack is tail.prev)
    private final TreeMap<Integer, List<Node>> map; // value -> nodes in stack order

    public MaxStack() {
        head = new Node(0);
        tail = new Node(0);
        head.next = tail;
        tail.prev = head;
        map = new TreeMap<>();
    }

    public void push(int x) {
        Node node = new Node(x);
        insertBeforeTail(node);                       // O(1) append to top
        map.computeIfAbsent(x, k -> new ArrayList<>()).add(node); // O(log n)
    }

    public int pop() {
        Node node = tail.prev;                        // top element
        unlink(node);
        removeFromMap(node);
        return node.val;
    }

    public int top() {
        return tail.prev.val;                         // O(1)
    }

    public int peekMax() {
        return map.lastKey();                          // largest value, O(log n)
    }

    public int popMax() {
        int max = map.lastKey();
        List<Node> nodes = map.get(max);
        Node node = nodes.remove(nodes.size() - 1);    // most recently pushed max
        if (nodes.isEmpty()) map.remove(max);
        unlink(node);                                  // O(1) removal from anywhere
        return max;
    }

    private void insertBeforeTail(Node node) {
        Node prev = tail.prev;
        prev.next = node;
        node.prev = prev;
        node.next = tail;
        tail.prev = node;
    }

    private void unlink(Node node) {
        node.prev.next = node.next;
        node.next.prev = node.prev;
    }

    private void removeFromMap(Node node) {
        List<Node> nodes = map.get(node.val);
        nodes.remove(node);                            // remove this exact reference
        if (nodes.isEmpty()) map.remove(node.val);
    }

    public static void main(String[] args) {
        MaxStack s = new MaxStack();
        s.push(5); s.push(1); s.push(5);
        System.out.println(s.top());      // 5
        System.out.println(s.popMax());   // 5
        System.out.println(s.top());      // 1
        System.out.println(s.peekMax());  // 5
        System.out.println(s.pop());      // 1
        System.out.println(s.top());      // 5
    }
}

/* COMPLEXITY: push/pop/peekMax/popMax O(log n), top O(1); Space O(n).
   TIPS/GOTCHAS: "Only remove the top-most maximum" is why each value maps to a LIST of nodes
   and we take the last one. The doubly linked list lets popMax unlink in O(1) - a plain array
   would force an O(n) shift. */
