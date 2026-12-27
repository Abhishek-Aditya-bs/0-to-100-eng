# 12. Cycle Finding

> **CSES 1197** · [Task page](https://cses.fi/problemset/task/1197)
> **Difficulty** ★★★★☆ · **Pattern** Bellman-Ford negative cycle
> **LeetCode cousin** none — pure CP (closest is LC 787's relaxation
> loop, which never has to report the cycle itself)
> **Harness** FastIO required

---

## 1. The problem

You are given a directed weighted graph. Find any cycle whose total
weight is negative, or report that none exists.

**Input.** First line `n` and `m`. Then `m` lines `a b c` — an edge
from `a` to `b` of weight `c`.

**Output.** If a negative cycle exists, print `YES` and on the next
line the cycle's nodes in visiting order, starting and ending at the
same node. Otherwise print `NO`. Any negative cycle is accepted.

**Constraints.**

| Quantity | Bound |
|---|---|
| `n` | `1 ≤ n ≤ 2500` |
| `m` | `1 ≤ m ≤ 5000` |
| `c` | `-10⁹ ≤ c ≤ 10⁹` |
| Limits | 1.00 s · 512 MB |

**Example.**

```
Input
4 5
1 2 1
2 4 1
3 1 1
4 1 -3
4 3 -2

Output
YES
1 2 4 1
```

That cycle weighs `1 + 1 − 3 = −1`. The judge accepts any rotation,
so `4 1 2 4` is equally correct — and is what the code below prints.

---

## 2. What is really being asked

**Bellman-Ford already detects negative cycles; the work here is
reporting one.** The detection half is the textbook extra round. The
half people fumble is turning "something still improved" into an
explicit list of nodes.

**There is no source node, so invent one.** The cycle may sit anywhere,
including a component nothing reaches. Initialising every `d[v] = 0`
is exactly a virtual source with a zero-weight edge to every node —
no extra node in the arrays, same effect.

**Then the parent pointers hold the answer.** Every relaxation records
*which edge* improved a node. Walking that chain backwards from any
node that improved in round `n` lands you inside a negative cycle,
and `n` hops are always enough.

---

## 3. Brute force

**The honest first idea: Floyd-Warshall and look at the diagonal.** A
negative cycle through node `i` shows up as `d[i][i] < 0` after the
triple loop, and the `next[][]` table reconstructs it. Correct, and
you already wrote it for CSES 1672.

**Cost.** Time `O(n³)`, space `O(n²)`.

```
n³ = 2500³ = 1.56 × 10¹⁰
Java ≈ 10⁸ simple ops/s  ⇒  ~156 s  ⇒  TLE (limit 1.00 s)
memory: 2500² longs = 50 MB     (this part is fine)
```

**Read it as:** the same algorithm that is comfortable at `n = 500` is
`125×` too slow at `n = 2500` — the cube punishes a `5×` bump hard.

- `n³` — the Floyd-Warshall relaxation count
- `50 MB` — the distance table, well inside the 512 MB cap

**The other dead end: DFS looking for a negative-weight loop.** Cycles
in a directed graph can number exponentially many, and "cheapest cycle
through each node" is not something a single DFS computes. The graph
is sparse (`m ≤ 5000`), which is the hint that an edge-driven
algorithm, not a table algorithm, is wanted.

---

## 4. Optimal approach

Run Bellman-Ford from the virtual source. In round `r`, record for
each improved node the edge that improved it. After `n` rounds any
node still improving is downstream of a negative cycle.

```
  par chain from x   (each par[v] → v is a real edge)

     x ◄── v₁ ◄── v₂ ◄── ● ◄── ● ◄── ●
                         │           ▲
                         └───────────┘   negative cycle
     ├────────── n hops ──────────┤
     a chain of n+1 nodes must repeat one, so after
     n backward hops you are provably on the cycle
```

**Read it as:** the parent chain is a walk backwards through the last
improving edges; it cannot stay outside the loop for more than `n`
steps, so `n` blind hops always land inside it.

- `par[v]` — the tail of the edge that most recently improved `v`
- `x` — any node that improved during round `n`

**Steps.**

1. `d[v] = 0` for every `v`; `par[v] = −1`.
2. Repeat `n` times: scan all `m` edges, relax `d[b] > d[a] + c`, set
   `par[b] = a`, remember the last improved node as `x`. If a whole
   round improves nothing, break — the answer is `NO`.
3. If the final round improved nothing, print `NO`.
4. Otherwise hop `x = par[x]` exactly `n` times.
5. Walk `par` from `x` collecting nodes until `x` repeats, reverse the
   list, print `YES` and the list.

**Invariant.** After step 4, `x` lies on a cycle of the parent graph,
and every cycle of the parent graph has negative total weight.

**Why the parent graph's cycles are negative.** Each `par` edge was
recorded when it strictly decreased its head's `d`. If the cycle's
weight were `≥ 0`, summing the inequalities `d[b] < d[a] + c` around
it would give `0 < 0`. Contradiction.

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
        int[] ea = new int[m], eb = new int[m], ec = new int[m];
        for (int i = 0; i < m; i++) {
            ea[i] = io.nextInt() - 1;
            eb[i] = io.nextInt() - 1;
            ec[i] = io.nextInt();
        }

        long[] d = new long[n];        // all 0 = virtual source
        int[] par = new int[n];
        Arrays.fill(par, -1);

        int x = -1;
        for (int r = 0; r < n; r++) {
            x = -1;
            for (int i = 0; i < m; i++) {
                long cand = d[ea[i]] + ec[i];
                if (cand < d[eb[i]]) {
                    d[eb[i]] = cand;
                    par[eb[i]] = ea[i];
                    x = eb[i];         // last node improved
                }
            }
            if (x == -1) break;        // settled early: no cycle
        }

        if (x == -1) {
            io.println("NO");
            io.flush();
            return;
        }

        for (int i = 0; i < n; i++) x = par[x];   // hop into cycle

        int[] cyc = new int[n + 1];
        int len = 0;
        for (int v = x; ; v = par[v]) {
            cyc[len++] = v;
            if (v == x && len > 1) break;
        }

        StringBuilder line = new StringBuilder();
        for (int i = len - 1; i >= 0; i--) {      // reverse = order
            line.append(cyc[i] + 1);
            if (i > 0) line.append(' ');
        }
        io.println("YES");
        io.println(line);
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
| Floyd-Warshall diagonal | `O(n³)` | `O(n²)` | ~156 s — TLE |
| Bellman-Ford + parents | `O(n·m)` | `O(n+m)` | `1.25·10⁷` — AC |

`n · m = 2500 × 5000 = 1.25 × 10⁷` relaxations — ~30 ms in Java.

---

## 7. Gotchas

- **`long` for `d`.** With in-round chaining the distances can sink to
  roughly `−n·m·10⁹ ≈ −1.25·10¹⁶`, six orders past `int`. Trap 3.
- **No `INF` sentinel here.** Because every `d` starts at `0` there is
  no unreachable state and no `INF + c` overflow to guard — one of the
  few relaxation loops in this folder that needs no guard at all.
- **Hop `n` times, not once.** `x` is where the improvement *landed*,
  which may be far downstream of the cycle. Skipping the hop loop
  prints a path with a tail and gets Wrong Answer, not a crash.
- **The cycle must repeat its first node.** The judge's sample prints
  `1 2 4 1`; `1 2 4` is rejected. Emit the start node twice.
- **Reverse before printing.** `par` points backwards, so collecting
  it directly yields the cycle traversed against its edges.
- **Any rotation is accepted.** Do not chase the sample's exact line —
  verify your own output by summing its edge weights instead.

---

## 8. Interview angle

- **The probe is "detect versus report".** Most candidates can say
  "run one extra Bellman-Ford round". The follow-up — "now hand me the
  cycle" — is where the parent array and the `n`-hop argument earn
  their keep. Rehearse the pigeonhole sentence.
- **Expect "why initialise every distance to zero?"** Because the
  cycle need not be reachable from node `1`. Say "virtual super-source
  with zero-weight edges", which is the same trick as a super-source
  in max-flow modelling.
- **Follow-up: find the *minimum mean* cycle.** That is Karp's
  algorithm, `O(n·m)` with a DP table over path lengths — worth naming
  even if you do not derive it.
- **Transfers to** arbitrage detection (a currency cycle whose log-rate
  product is negative), the classic system-design flavoured version of
  this exact question.
