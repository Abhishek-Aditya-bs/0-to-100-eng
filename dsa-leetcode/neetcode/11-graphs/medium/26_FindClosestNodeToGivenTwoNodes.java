/*
Problem 26: Find Closest Node to Given Two Nodes  [Graphs | Medium]
LeetCode: 2359 - https://leetcode.com/problems/find-closest-node-to-given-two-nodes/

--- PROBLEM STATEMENT ---
You are given a directed graph of n nodes (0..n-1) where each node has AT MOST one outgoing
edge. The graph is given as an array edges where edges[i] is the node that i points to, or
-1 if i has no outgoing edge. You are also given two nodes node1 and node2. Return the index
of a node that BOTH node1 and node2 can reach, such that the maximum of the two distances
(node1->that node, node2->that node) is MINIMIZED. If multiple, return the smallest index;
if no such node, return -1.
Constraints: n == edges.length, 1 <= n <= 10^5, -1 <= edges[i] < n, edges[i] != i.

Example:
  Input: edges = [2,2,3,-1], node1 = 0, node2 = 1
  Output: 2
  (From 0: dist to 2 is 1. From 1: dist to 2 is 1. max=1, minimized at node 2.)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
For each candidate target node t, walk from node1 following edges to find dist(node1->t) and
separately walk from node2 to find dist(node2->t), then track the t that minimizes the max of
the two. Computing a distance per candidate by re-walking is O(n) each, and there are n
candidates, giving O(n^2) time, O(n) space. This repeats the same path walks many times.

--- OPTIMAL (how I'd explain it in an interview) ---
Since each node has at most one outgoing edge, the reachable set from a start is just a
simple chain (until it hits -1 or repeats). Do ONE linear walk from node1 recording dist1[]
for every node it can reach, and another walk from node2 recording dist2[]. Then scan all
nodes: a node is a valid meeting point if both dist1 and dist2 are set; among those minimize
max(dist1[i], dist2[i]), breaking ties by smallest index (achieved by scanning i ascending).
This is O(n) time and space.
*/

import java.util.Arrays;

class FindClosestNodeToGivenTwoNodes {
    public int closestMeetingNode(int[] edges, int node1, int node2) {
        int n = edges.length;
        int[] d1 = distances(edges, node1); // shortest dist from node1 to every reachable node
        int[] d2 = distances(edges, node2);

        int ans = -1, best = Integer.MAX_VALUE;
        for (int i = 0; i < n; i++) {
            if (d1[i] == -1 || d2[i] == -1) continue; // must be reachable from BOTH
            int maxDist = Math.max(d1[i], d2[i]);
            if (maxDist < best) { best = maxDist; ans = i; } // ascending i => ties pick smallest index
        }
        return ans;
    }

    // walk the single-outgoing-edge chain from start, recording distance to each node (-1 = unreachable)
    private int[] distances(int[] edges, int start) {
        int[] dist = new int[edges.length];
        Arrays.fill(dist, -1);
        int cur = start, d = 0;
        while (cur != -1 && dist[cur] == -1) { // stop at chain end or when we loop back
            dist[cur] = d++;
            cur = edges[cur];
        }
        return dist;
    }

    public static void main(String[] args) {
        FindClosestNodeToGivenTwoNodes sol = new FindClosestNodeToGivenTwoNodes();
        System.out.println(sol.closestMeetingNode(new int[]{2,2,3,-1}, 0, 1)); // expected 2
        System.out.println(sol.closestMeetingNode(new int[]{1,2,-1}, 0, 2));   // expected 2
    }
}

/* COMPLEXITY: Time O(n), Space O(n).
   TIPS/GOTCHAS: Each node has <=1 outgoing edge, so the "reachable set" is a chain that can
   cycle - guard against infinite loops with the dist[cur] == -1 check. Tie-break by scanning
   indices in ascending order. A node can be its own meeting point (distance 0). */
