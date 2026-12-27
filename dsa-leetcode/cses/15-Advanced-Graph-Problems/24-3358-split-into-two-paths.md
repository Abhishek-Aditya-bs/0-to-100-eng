# 24. Split into Two Paths

> **CSES 3358** · [Task page](https://cses.fi/problemset/task/3358)
> **Difficulty** ★★★★★ · **Pattern** Topological order + two-tail DP
> **LeetCode cousin** none — pure CP. LC 210 *Course Schedule II*
> shares the topological sort and nothing else
> **Harness** FastIO required

---

## 1. The problem

Given a directed **acyclic** graph, cut the whole node set into two
paths: every node lies on exactly one path, and consecutive nodes of a
path must be joined by an edge of the graph. Edges you do not use are
ignored, and one of the two paths may be empty.

**Input.** First line `n m`; then `m` lines `a b`, one directed edge
`a → b` each.
**Output.** `NO`, or `YES` and two lines, each holding a node count
followed by that path's nodes in order.

| Quantity | Bound |
|---|---|
| `n` nodes | `2 ≤ n ≤ 2·10⁵` |
| `m` edges | `0 ≤ m ≤ 5·10⁵` |
| time / memory | 1.00 s / 512 MB |

**Example**

```
Input        Output
5 4          YES
1 2          2 1 2
1 4          3 3 4 5
3 4
4 5
```

`1→2` is a path, `3→4→5` is a path, and `{1,2} ∪ {3,4,5}` is every
node exactly once. The second sample — edges `1→2, 1→3, 1→4, 1→5` —
prints `NO`: nodes `2,3,4,5` are pairwise non-adjacent, so each path
holds at most one of them and two paths cover two of the four.

---

## 2. What is really being asked

**This is minimum path cover, capped at two.** "Can two vertex-disjoint
paths cover every node?" is "is the DAG's minimum path cover ≤ 2?".
Naming that is the first half of the interview; refusing to *solve* it
with the textbook machinery is the second half.

**The costume comes off with one observation.** Both paths use only
forward edges, so in any fixed topological order `v₁ … vₙ` they appear
as two increasing subsequences that together use every index. Restate
it that way: deal `v₁ … vₙ` left to right onto two piles, and you may
drop `vᵢ` on a pile only if that pile's top `u` has an edge `u → vᵢ`.

**Then the state collapses.** Right after dealing `vᵢ`, one pile's top
*is* `vᵢ`. So the entire configuration is "the top of the other pile" —
a single node. Collapsing a pair of tails into one tail is what turns
an exponential search into a linear scan.

---

## 3. Brute force

**The honest first idea.** Each node goes to pile A or pile B: try all
`2ⁿ` assignments, validate each in `O(n)`. Time `O(2ⁿ·n)`, space
`O(n)`.

**The textbook answer is bipartite matching — also too slow.** The
minimum vertex-disjoint path cover of a DAG is `n − (maximum
matching)` of the split graph: node `u` gets a left copy `u_out` and a
right copy `u_in`, and edge `u → v` becomes `u_out — v_in`. So two
paths suffice ⇔ the maximum matching is `≥ n − 2`, which Hopcroft–Karp
decides in `O(m √n)`.

```
2ⁿ·n  at n = 30 : 3·10¹⁰ ops      ⇒ ~300 s
m·√n            : 5·10⁵ × 448
                = 2.2·10⁸ ops     ⇒ ~2 s
Java does ~10⁸ simple ops/s ⇒ both TLE (limit 1.00 s)
```

**Read it as:** the exponential dies four orders of magnitude early,
and the general reduction costs a factor `√n` more than this problem
needs — it answers *how many* paths when we asked "at most two?".

---

## 4. Optimal approach

```
topological order  ────────────────────────────►

  v1   v2   v3   v4   v5   v6   │   v7
  A    B    A    A    B    A    │    ?
                      │    └──────  pile A top = v6 (just placed)
                      └───────────  pile B top = v5  ( = t )

  two legal ways to place v7:
    chain   needs edge v6 → v7 :  A grows, t stays v5
    cross   needs edge v5 → v7 :  B grows, t becomes v6
```

**Read it as:** the two tails are always "the node just placed" and
"one older node `t`"; each step extends one of them, and a cross swaps
which tail is the fresh one.

- `t` — tail of the pile that did **not** receive the last node
- `t = 0` — sentinel for "second pile still empty", so any node may
  start it

1. **Kahn** gives `ord[0..n-1]`. Any valid order works: both paths are
   increasing in *every* topological order, so the answer cannot
   depend on which one you compute.
2. Let `S_i` be the set of values `t` can take after `ord[0..i]` are
   placed; `S₀ = {0}`.
3. For `v = ord[i]`, `p = ord[i-1]`, walk the **in-edges of `v` once**
   and learn `chain` (does `p → v` exist) and `w` (a member of
   `S_{i-1}` with an edge into `v`; the sentinel `0` counts).

```
 chain,    w found :  S_i = S_(i-1) ∪ {p}
 chain,    no w    :  S_i = S_(i-1)
 no chain, w found :  S_i = {p}          (set collapses)
 no chain, no w    :  S_i = ∅            → print NO
```

**Read it as:** a chain move keeps every old option alive, a cross move
adds exactly one new option `p`, and a step with no chain edge throws
away every option but `p`.

4. `S` never recovers from `∅`, so the first empty set is a final `NO`.
5. **Reconstruct backwards** from any `t ∈ S_{n-1}`. At step `i`, if
   `t == ord[i-1]` the move was a cross — the just-placed node can
   never be the *other* tail — so `pred[ord[i]] = wᵢ` and `t` becomes
   `wᵢ`; otherwise it was a chain and `pred[ord[i]] = ord[i-1]`.

**Invariant.** After step `i`, `S_i` is exactly the set of nodes that
can be the second path's tail in *some* legal dealing of `ord[0..i]`,
and `ord[i] ∉ S_i` — which is what makes the reconstruction test
unambiguous.

**Why it is linear.** `S` gains at most one element per step and is
only cleared wholesale, so a version stamp (`mark[v] == ver`) clears it
in `O(1)`; every membership test rides along one node's in-edge scan,
so the tests total `Σ indeg(v) = m`. Nothing recurses — Kahn is a
queue — so the `2·10⁵` stack-depth hazard never arises.

---

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;

public class Main {

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt(), m = io.nextInt();
        int[] ea = new int[m], eb = new int[m];
        int[] os = new int[n + 2], is = new int[n + 2];
        for (int i = 0; i < m; i++) {
            int a = io.nextInt(), b = io.nextInt();
            ea[i] = a; eb[i] = b;
            os[a + 1]++; is[b + 1]++;
        }
        for (int v = 1; v <= n + 1; v++) {
            os[v] += os[v - 1];
            is[v] += is[v - 1];
        }
        int[] oto = new int[m], ito = new int[m];
        int[] cur = new int[n + 2];
        System.arraycopy(os, 0, cur, 0, n + 2);
        for (int i = 0; i < m; i++) oto[cur[ea[i]]++] = eb[i];
        System.arraycopy(is, 0, cur, 0, n + 2);
        for (int i = 0; i < m; i++) ito[cur[eb[i]]++] = ea[i];

        // Kahn topological order
        int[] deg = new int[n + 1];
        int[] ord = new int[n];
        int qt = 0;
        for (int v = 1; v <= n; v++) {
            deg[v] = is[v + 1] - is[v];
            if (deg[v] == 0) ord[qt++] = v;
        }
        for (int qh = 0; qh < qt; qh++) {
            int u = ord[qh];
            for (int e = os[u]; e < os[u + 1]; e++)
                if (--deg[oto[e]] == 0) ord[qt++] = oto[e];
        }

        // S = possible tails of the *other* path; 0 = it is empty
        int[] mark = new int[n + 1];
        int[] mem = new int[n + 2];
        int[] wit = new int[n];
        int ver = 1, cnt = 0;
        mark[0] = ver; mem[cnt++] = 0;
        boolean ok = true;
        for (int i = 1; i < n && ok; i++) {
            int v = ord[i], prev = ord[i - 1];
            boolean chain = false;
            int w = mark[0] == ver ? 0 : -1;
            for (int e = is[v]; e < is[v + 1]; e++) {
                int u = ito[e];
                if (u == prev) chain = true;
                else if (w < 0 && mark[u] == ver) w = u;
            }
            wit[i] = w;
            if (chain) {
                if (w >= 0) { mark[prev] = ver; mem[cnt++] = prev; }
            } else if (w >= 0) {
                ver++; cnt = 0;
                mark[prev] = ver; mem[cnt++] = prev;
            } else ok = false;
        }
        if (!ok) { io.println("NO"); io.flush(); return; }

        int t = 0;
        for (int j = 0; j < cnt; j++)
            if (mem[j] != 0) { t = mem[j]; break; }
        io.println("YES");
        int[] pred = new int[n + 1];
        int tail1, tail2;
        if (t == 0) {                    // one Hamiltonian chain
            for (int i = 1; i < n; i++) pred[ord[i]] = ord[i - 1];
            pred[ord[n - 1]] = 0;        // cut the last node off
            tail1 = ord[n - 2]; tail2 = ord[n - 1];
        } else {
            int c = t;
            for (int i = n - 1; i >= 1; i--) {
                int v = ord[i], prev = ord[i - 1];
                if (c == prev) { pred[v] = wit[i]; c = wit[i]; }
                else pred[v] = prev;
            }
            tail1 = ord[n - 1]; tail2 = t;
        }
        pred[ord[0]] = 0;
        int[] buf = new int[n];
        walk(io, pred, buf, tail1);
        walk(io, pred, buf, tail2);
        io.flush();
    }

    static void walk(FastIO io, int[] pd, int[] buf, int tail) {
        int k = 0;
        for (int v = tail; v != 0; v = pd[v]) buf[k++] = v;
        StringBuilder sb = new StringBuilder();
        sb.append(k);
        for (int i = k - 1; i >= 0; i--)
            sb.append(' ').append(buf[i]);
        io.println(sb);
    }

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
| `2ⁿ` pile assignment | `O(2ⁿ·n)` | `O(n)` | dead past `n = 25` |
| Hopcroft–Karp cover | `O(m√n)` | `O(n+m)` | `2.2·10⁸` — TLE |
| Topo order + tail DP | `O(n+m)` | `O(n+m)` | `7·10⁵` — 0.18 s |

---

## 7. Gotchas

- **Record the witness while you have it.** `wit[i]` is captured on the
  forward scan; a later collapse destroys `S`, so a backtrack that
  re-derives a witness from the *final* `S` will pick a node that was
  never a legal predecessor at step `i`.
- **`ord[i-1]` is never in `S_{i-1}`.** Reconstruction leans on that to
  tell a cross from a chain. Add the fresh tail to `S` in the same step
  you read it and the backtrack walks in circles.
- **The set clear must be `O(1)`.** `Arrays.fill(mark, 0)` on every
  collapse is `O(n²)` overall — `4·10¹⁰` at the top bound. The version
  counter is the whole trick.
- **Prefer a non-zero `t`.** `t = 0` means the order is one Hamiltonian
  chain; a second path of `0` nodes is legal, but slicing the last node
  off is free and dodges the argument.
- **`5·10⁵` edges in, `2·10⁵` numbers out.** `Scanner` alone loses the
  1.00 s; one `StringBuilder` and one flush on the way out. Parallel
  edges are legal (self-loops are not) and change nothing.

---

## 8. Interview angle

- The probe is whether you can *name* minimum path cover and then
  decline to use it. "Path cover is bipartite matching, `n − max
  matching`, Hopcroft–Karp `O(m√n)`" earns the credit; seeing that a
  cap of two collapses the state to one tail is what passes in 1.00 s.
- **Expected follow-up: "now do `k` paths."** For general `k` you are
  back to matching. For fixed `k` the state becomes the multiset of the
  `k−1` older tails — `O(n^{k-1})` states. The trick genuinely does not
  scale, and saying so is the answer.
- **Second follow-up: "drop the acyclicity."** No topological order
  exists, and `k = 1` is then Hamiltonian path — NP-hard. Every step
  here rests on the DAG.
- The reusable move is **state collapse**: when one half of a pair is
  forced by the loop index, the DP is one dimension smaller than it
  looks. Same instinct as the classic "split this array into two
  monotone subsequences", where the only state worth keeping is the
  tail of the *other* subsequence.
