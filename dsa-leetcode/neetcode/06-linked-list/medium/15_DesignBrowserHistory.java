/*
Problem 15: Design Browser History  [Linked List | Medium]
LeetCode: 1472 - https://leetcode.com/problems/design-browser-history/

--- PROBLEM STATEMENT ---
You have a browser of one tab where you start on the `homepage`. Design the BrowserHistory class:
  - BrowserHistory(String homepage): initialize on homepage.
  - void visit(String url): visit url from the current page. This CLEARS all forward history.
  - String back(int steps): move back up to `steps` pages; if you can only go back x < steps
    pages, go back only x steps. Return the current url.
  - String forward(int steps): move forward up to `steps` pages, clamped similarly. Return current url.
Constraints: 1 <= homepage/url length <= 20; at most 5000 total calls; 1 <= steps <= 100.

Example:
  BrowserHistory bh = new BrowserHistory("leetcode.com");
  bh.visit("google.com"); bh.visit("facebook.com"); bh.visit("youtube.com");
  bh.back(1);    // "facebook.com"
  bh.back(1);    // "google.com"
  bh.forward(1); // "facebook.com"
  bh.visit("linkedin.com"); // forward history cleared
  bh.forward(2); // "linkedin.com" (cannot move forward)
  bh.back(2);    // "google.com"
  bh.back(7);    // "leetcode.com" (clamped)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
A doubly linked list where each node is a page; a `current` pointer tracks where you are.
visit creates a node, links it after current, and severs the old forward chain. back/forward
walk the prev/next pointers up to `steps` times. This works in O(steps) per move but linked
nodes add overhead and the array version is simpler and just as fast.

--- OPTIMAL (how I'd explain it in an interview) ---
Use a dynamic array (ArrayList) as a stack of visited urls plus two integers: `current` (index
of the page we are on) and `lastValid` (highest reachable forward index). visit overwrites/adds
at current+1 and sets lastValid = current = current+1, which logically discards forward history.
back/forward just clamp current within [0, lastValid]. All ops are O(1) amortized.
*/

import java.util.ArrayList;
import java.util.List;

class DesignBrowserHistory {

    private final List<String> history = new ArrayList<>();
    private int current;    // index of the page we are currently viewing
    private int lastValid;  // largest index reachable by going forward

    public DesignBrowserHistory(String homepage) {
        history.add(homepage);
        current = 0;
        lastValid = 0;
    }

    public void visit(String url) {
        current++;
        // Reuse the slot if it exists, otherwise grow the list
        if (current < history.size()) history.set(current, url);
        else history.add(url);
        // Visiting clears forward history: nothing beyond 'current' is reachable
        lastValid = current;
    }

    public String back(int steps) {
        // Move back but never before index 0
        current = Math.max(0, current - steps);
        return history.get(current);
    }

    public String forward(int steps) {
        // Move forward but never past the last valid (un-cleared) index
        current = Math.min(lastValid, current + steps);
        return history.get(current);
    }

    public static void main(String[] args) {
        DesignBrowserHistory bh = new DesignBrowserHistory("leetcode.com");
        bh.visit("google.com");
        bh.visit("facebook.com");
        bh.visit("youtube.com");
        System.out.println(bh.back(1));     // facebook.com
        System.out.println(bh.back(1));     // google.com
        System.out.println(bh.forward(1));  // facebook.com
        bh.visit("linkedin.com");           // clears forward history
        System.out.println(bh.forward(2));  // linkedin.com (clamped, nothing ahead)
        System.out.println(bh.back(2));     // google.com
        System.out.println(bh.back(7));     // leetcode.com (clamped to index 0)
    }
}

/* COMPLEXITY: visit/back/forward all O(1) amortized; Space O(n) for visited urls.
   TIPS/GOTCHAS: The key trick is tracking 'lastValid' separately from list size so visit can
   logically truncate forward history without actually shrinking the array. Always clamp current
   into [0, lastValid]. */
