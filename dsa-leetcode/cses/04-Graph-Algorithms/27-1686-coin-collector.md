# 27. Coin Collector

> **CSES 1686** · [Task page](https://cses.fi/problemset/task/1686)
> **Difficulty** ★★★★☆ · **Pattern** SCC condensation + DAG longest path
> **LeetCode cousin** Largest Color Value in a Directed Graph (LC 1857)
> — same shape: kill the cycles, then DP along a topological order
> **Harness** FastIO required

---

## 1. The problem

A cave has `n` rooms and `m` one-way tunnels. Room `i` holds `kᵢ`
coins. You may start in any room and stop in any room, walking along
tunnels. A room's coins are collected the first time you enter it.
Maximise the coins collected.

**Input.** First line `n` and `m`. Second line `k₁ … kₙ`. Then `m`
lines `a b` — a one-way tunnel from room `a` to room `b`.

**Output.** One integer: the maximum number of coins.

**Constraints.**

| Quantity | Bound |
|---|---|
| `n` | `1 ≤ n ≤ 10⁵` |
| `m` | `1 ≤ m ≤ 2·10⁵` |
| `kᵢ` | `1 ≤ kᵢ ≤ 10⁹` |
| `a`, `b` | `1 ≤ a, b ≤ n` |
| Limits | 1.00 s · 512 MB |

**Example.**

```
Input
4 4
4 5 2 7
1 2
2 1
1 3
2 4

Output
16
```

Rooms 1 and 2 form a two-way loop, so you can take both (`4 + 5 = 9`)
and still leave from room 2. Going on to room 4 adds `7`, for `16`.
Choosing room 3 instead would only add `2`.

---

## 2. What is really being asked

**A cycle is free money, and that is the whole insight.** If two rooms
sit on a common cycle you can tour the entire cycle, bank every coin
on it, and return to any room in it to continue. A strongly connected
component therefore behaves as a *single super-room* worth the sum of
its members' coins.

**Once the cycles are collapsed, the graph is a DAG.** The condensation
of any digraph is acyclic — that was the closing observation of
problem 25. On a DAG, "the best walk" is just the longest weighted
path, and longest path on a DAG is a one-line DP in topological order.
(On a general graph, longest path is NP-hard. Collapsing the cycles is
exactly what buys you tractability.)

**So this is problem 25 plus four lines of arithmetic.** Run Kosaraju,
sum the coins per component, build the condensation edge list, and
sweep components in reverse topological order taking
`dp[c] = w[c] + max(dp of successors)`. The answer is the largest
`dp[c]`, not `dp` at a particular root.

---

## 3. Brute force

**The honest first idea: enumerate walks.** From every start room, DFS
along tunnels carrying a visited set, adding a room's coins the first
time you enter it, and record the best total seen.

**Cost.** Time exponential in the worst case, space `O(n)`.

```
a DAG of 30 rooms in a diamond chain has 2¹⁵ distinct paths
n = 10⁵  ⇒  the number of walks is not bounded by any polynomial
Java does ~10⁸ simple ops/s  ⇒  hopeless well before n = 40
```

**Read it as:** "try every route" is not a slow algorithm here, it is a
non-algorithm — the count of routes is not polynomial in `n`.

- visited set — needed because a room pays out only once
- the branching factor — every fork doubles the work

**The tempting repair is wrong, and knowing why is the point.** "Pick
the start room whose reachable set has the largest coin total" sounds
right and fails immediately:

```
  tunnels   1 → 2 ,  1 → 3          coins  1, 5, 5

  reachable from room 1 = {1,2,3}   total 11
  but a walk must pick ONE branch:  1 → 2  gives  1 + 5 = 6
```

**Read it as:** reachability is a *set*, a walk is a *path*, and at a
fork you keep only one branch — so summing the reachable set invents
coins that no single walk can collect.

- the fork at room 1 — two successors, one choice
- `11` vs `6` — the gap the naive sum makes up

That failure is exactly why the DP takes a **max** over successors and
never a sum.

---

## 4. Optimal approach

Collapse every SCC into one weighted node, then run a longest-path DP
backwards along the resulting DAG.

```
  rooms  1  2  3  4        coins  4  5  2  7
  tunnels  1→2  2→1  1→3  2→4

        ┌───────────┐
        │  1  ⇄  2  │   one SCC, weight 4 + 5 = 9
        └──┬─────┬──┘
           │     │
           ▼     ▼
         ( 3 ) ( 4 )
           2     7

  dp, sinks first
      dp[3] = 2
      dp[4] = 7
      dp[1,2] = 9 + max(2, 7) = 16       ◄── answer
```

**Read it as:** the loop between rooms 1 and 2 becomes one room worth
9 coins; from there the DP takes the better of the two exits, never
both.

- `w[c]` — total coins inside component `c`
- `dp[c]` — best coins on a walk that *starts* inside component `c`
- sinks first — components with no outgoing condensation edge

**Steps.**

1. Read coins and tunnels; build forward and reverse CSR graphs.
2. Run the iterative Kosaraju from problem 25. It labels components
   `1 … k` in topological order of the condensation — label `1` is a
   source, so **every condensation edge goes from a smaller label to a
   larger one**.
3. Accumulate `w[comp[v]] += k[v]` over all rooms, in `long`.
4. For each original tunnel `a → b` with `comp[a] ≠ comp[b]`, emit a
   condensation edge; build a CSR over the `k` components.
5. Sweep `c` from `k` down to `1`, setting
   `dp[c] = w[c] + max(dp[d])` over condensation edges `c → d`, and
   track the running best. Print it.

**Invariant.** When `dp[c]` is computed, every component reachable
from `c` already has its final `dp` — guaranteed by the label ordering
from step 2, no separate topological sort required.

**Why the labels are already topological.** Kosaraju's second pass
walks the finish-time order backwards, which visits the condensation
from sources to sinks (proved in problem 25). A descending loop over
labels is therefore a reverse topological sweep, free of charge. Swap
in Tarjan and its labels come out reversed, so the loop must run
`1 … k` — check your routine's convention, never assume it.

**Why intra-component tunnels must be dropped.** A tunnel inside an
SCC becomes a self-loop `c → c`, and `dp[c] = w[c] + max(…, dp[c])`
defines nothing. The `comp[a] != comp[b]` guard in step 4 is what
keeps the recurrence well-founded.

**Why nothing recurses.** A cave shaped like one `10⁵`-room corridor
is `10⁵` frames deep, so a recursive DFS — for the SCC pass or for a
memoised longest-path DP — overflows the JVM's `~512 kB` default stack
and CSES reports a runtime error, not a wrong answer. Both passes
below are flat `int[]` loops and the DP is a descending `for`, so no
`1 << 26` stack thread is needed. Toolkit trap 5.

---

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;
import java.util.Arrays;

public class Main {

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt(), m = io.nextInt();
        int[] coin = new int[n + 1];
        for (int v = 1; v <= n; v++) coin[v] = io.nextInt();
        int[] ea = new int[m], eb = new int[m];
        int[] stF = new int[n + 2], stR = new int[n + 2];
        for (int i = 0; i < m; i++) {
            int a = io.nextInt(), b = io.nextInt();
            ea[i] = a;
            eb[i] = b;
            stF[a + 1]++;
            stR[b + 1]++;
        }
        for (int v = 0; v <= n; v++) {
            stF[v + 1] += stF[v];
            stR[v + 1] += stR[v];
        }
        int[] toF = new int[m], toR = new int[m];
        int[] pf = Arrays.copyOf(stF, n + 2);
        int[] pr = Arrays.copyOf(stR, n + 2);
        for (int i = 0; i < m; i++) {
            toF[pf[ea[i]]++] = eb[i];
            toR[pr[eb[i]]++] = ea[i];
        }

        // ---- Kosaraju pass 1: finish order, iterative ----
        int[] it = Arrays.copyOf(stF, n + 1);
        int[] stk = new int[n + 1];
        int[] order = new int[n];
        boolean[] vis = new boolean[n + 1];
        int oc = 0;
        for (int s = 1; s <= n; s++) {
            if (vis[s]) continue;
            vis[s] = true;
            int top = 0;
            stk[top++] = s;
            while (top > 0) {
                int u = stk[top - 1];
                if (it[u] < stF[u + 1]) {
                    int v = toF[it[u]++];
                    if (!vis[v]) {
                        vis[v] = true;
                        stk[top++] = v;
                    }
                } else {
                    order[oc++] = u;
                    top--;
                }
            }
        }

        // ---- pass 2: labels 1..k, sources get small labels ----
        int[] comp = new int[n + 1];
        int[] q = new int[n + 1];
        int k = 0;
        for (int i = n - 1; i >= 0; i--) {
            int s = order[i];
            if (comp[s] != 0) continue;
            k++;
            int qh = 0, qt = 0;
            comp[s] = k;
            q[qt++] = s;
            while (qh < qt) {
                int u = q[qh++];
                for (int e = stR[u]; e < stR[u + 1]; e++) {
                    int v = toR[e];
                    if (comp[v] == 0) {
                        comp[v] = k;
                        q[qt++] = v;
                    }
                }
            }
        }

        long[] w = new long[k + 2];
        for (int v = 1; v <= n; v++) w[comp[v]] += coin[v];

        // ---- condensation CSR, intra-component edges dropped ----
        int cc = 0;
        int[] cs = new int[k + 2];
        for (int i = 0; i < m; i++) {
            if (comp[ea[i]] != comp[eb[i]]) {
                cs[comp[ea[i]] + 1]++;
                cc++;
            }
        }
        for (int c = 0; c <= k; c++) cs[c + 1] += cs[c];
        int[] cto = new int[cc];
        int[] pc = Arrays.copyOf(cs, k + 2);
        for (int i = 0; i < m; i++) {
            int x = comp[ea[i]], y = comp[eb[i]];
            if (x != y) cto[pc[x]++] = y;
        }

        // ---- longest path, reverse topological sweep ----
        long[] dp = new long[k + 2];
        long best = 0;
        for (int c = k; c >= 1; c--) {
            long mx = 0;
            for (int e = cs[c]; e < cs[c + 1]; e++) {
                long d = dp[cto[e]];
                if (d > mx) mx = d;
            }
            dp[c] = w[c] + mx;
            if (dp[c] > best) best = dp[c];
        }
        io.println(best);
        io.flush();
    }

    // ---------- harness, 00-Java-Toolkit.md §3 ----------
    static class FastIO {
        private final DataInputStream in;
        private final byte[] buf = new byte[1 << 16];
        private int ptr = 0, len = 0;
        private final StringBuilder sb = new StringBuilder();

        FastIO() { in = new DataInputStream(System.in); }

        private int read() throws IOException {
            if (ptr == len) {
                len = in.read(buf, 0, buf.length);
                ptr = 0;
                if (len <= 0) return -1;
            }
            return buf[ptr++];
        }

        int nextInt() throws IOException {
            int c = read();
            while (c <= ' ') c = read();
            boolean neg = c == '-';
            if (neg) c = read();
            int x = 0;
            while (c >= '0') { x = x * 10 + c - '0'; c = read(); }
            return neg ? -x : x;
        }

        void println(Object o) { sb.append(o).append('\n'); }
        void flush() { System.out.print(sb); System.out.flush(); }
    }
}
```

---

## 6. Complexity

| Approach | Time | Space | Verdict at max n |
|---|---|---|---|
| Enumerate all walks | exponential | `O(n)` | dead past n ≈ 40 |
| Sum reachable set | `O(n(n+m))` | `O(n+m)` | wrong *and* slow |
| SCC + DAG longest path | `O(n+m)` | `O(n+m)` | `3·10⁵` — AC |

Memory: two CSR graphs plus the condensation and about eight `int[]`
scratch arrays — roughly 8 MB.

---

## 7. Gotchas

- **`long` for every total.** `n · kᵢ = 10⁵ × 10⁹ = 10¹⁴`, fifty
  thousand times past `int`. `w[]`, `dp[]`, `best` and the local `mx`
  are all `long`; `coin[]` itself may stay `int`. Toolkit trap 3.
- **The answer is `max(dp[c])`, not `dp[1]`.** The best walk need not
  start in a source component — a graph of isolated rooms has no
  edges at all, and the answer is simply the richest room.
- **Drop tunnels whose ends share a component.** Left in, they become
  self-loops in the condensation and the recurrence reads `dp[c]` on
  both sides. The guard is one comparison.
- **Do not deduplicate condensation edges.** Parallel edges `c → d`
  cost one extra `max` each and change nothing. Deduplicating with a
  `HashSet<Long>` would add boxing to a `2·10⁵` loop — toolkit trap 6,
  for zero benefit.
- **Know which way your SCC labels run.** This Kosaraju emits sources
  first, so the DP sweeps `k … 1`. Tarjan emits sinks first and the
  sweep must be `1 … k`. Flip it and the DP reads uninitialised zeros
  and quietly prints the largest single component's weight.
- **Nothing recurses, by construction.** A `10⁵`-room corridor would
  overflow a recursive DFS or a memoised DP. Toolkit trap 5.

---

## 8. Interview angle

- **The probe is "why is a whole cycle collectible?"** Say it
  precisely: inside an SCC every room reaches every other, so you can
  tour all of them and return to any exit you like — the component
  costs nothing to fully harvest. That single sentence turns an
  NP-hard-looking longest-path question into a linear one.
- **Expect "isn't longest path NP-hard?"** Yes, on a general graph. It
  is linear on a DAG, and condensation is precisely the operation that
  hands you a DAG. Naming both halves of that is the answer they want.
- **Expect the follow-up "what if coins could be negative?"** The DP
  still works, but the base case changes: you may stop early, so
  `dp[c] = w[c] + max(0, best successor)` and the best answer may be a
  single component. Handle the "empty walk" case explicitly.
- **Transfers to** LC 1857 (longest colour count, SCC or cycle-check
  plus DAG DP), CSES 1680 Longest Flight Route (the same DP on a graph
  that is already acyclic), and build-system critical-path analysis —
  where the cycle collapse is exactly what a dependency resolver does
  before scheduling.
