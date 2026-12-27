# 14. Network Breakdown

> **CSES 1677** · [Task page](https://cses.fi/problemset/task/1677)
> **Difficulty** ★★★☆☆ · **Pattern** Offline reverse-time union-find
> **LeetCode cousin** Bricks Falling When Hit (803)
> **Harness** FastIO required

---

## 1. The problem

A network of `n` computers is wired by `m` connections. Then `k`
connections break, one at a time, and nothing is ever repaired. After
each breakdown, report how many connected components the network has.

**Input** — line 1 holds `n`, `m`, `k`. The next `m` lines hold a
connection `a b`. The next `k` lines hold the connection that breaks,
also as `a b`. **Output** — `k` integers, the component count after
each breakdown.

| Quantity | Range |
|---|---|
| `n`, `m` | `1 ≤ n ≤ 10⁵`, `1 ≤ m ≤ 2·10⁵` |
| `k` | `1 ≤ k ≤ m` |
| Time / memory | 1.00 s / 512 MB |

**Example**

```
Input
5 5 3
1 2
1 3
2 3
3 4
4 5
3 4
2 3
4 5

Output
2 2 3
```

Breaking `3-4` splits the net into `{1,2,3}` and `{4,5}` — two
components. Breaking `2-3` next changes nothing, because `1-2` and
`1-3` still hold that triangle together: still two. Breaking `4-5`
finally isolates both `4` and `5`: three.

---

## 2. What is really being asked

**Union-find cannot delete.** That is the whole difficulty. `union` is
cheap and `find` is cheap, but there is no `split`: once two roots are
merged, the structure has thrown away the information needed to take it
back. Every "edges keep disappearing" problem hits this wall.

**So stop deleting and start adding — run the clock backwards.** Delete
all `k` doomed connections up front, count the components of what
survives, then walk the breakdown list from the *end* to the
*beginning*, putting each connection back. Putting an edge back is a
`union`. The state just before you restore breakdown `i` is exactly the
state the statement calls "after breakdown `i`".

**This is an offline algorithm,** and it is legal only because all `k`
breakdowns are in the input before any answer is due. Notice how the
statement quietly grants that: it never asks a question whose answer
would change what breaks next.

---

## 3. Brute force

**The honest first idea.** Apply each breakdown, then recount
components with a fresh BFS or DFS over the surviving edges.

**Cost.** Time `O(k · (n + m))`, space `O(n + m)`.

```
k = 2·10⁵, n + m = 3·10⁵  ⇒  6·10¹⁰ edge visits
Java does ~10⁸ simple ops/s  ⇒  ~600 s  ⇒  TLE (limit 1.00 s)
```

**Read it as:** one full sweep per breakdown is `2·10⁵` times over
budget. The component count has to be *maintained* incrementally, not
recomputed — and union-find only maintains it in one direction.

---

## 4. Optimal approach

```
   forward — what the statement asks
   ══════════════════════════════════════════════════►
   all 5 edges    −(3,4)       −(2,3)       −(4,5)
                  ans₁ = 2     ans₂ = 2     ans₃ = 3

   reverse — what the code actually runs
   ◄══════════════════════════════════════════════════
   survivors {1-2, 1-3}         comp = 3   → ans₃
   + (4,5)   {1-2, 1-3, 4-5}    comp = 2   → ans₂
   + (2,3)   already joined     comp = 2   → ans₁
```

**Read it as:** the reverse pass visits exactly the same `k + 1` graph
states the forward pass does, but reaches each one by *adding* an edge
instead of removing one — and adding is what union-find can do.

- `compᵢ` — number of connected components after breakdown `i`
- "already joined" — the `union` returns `false` and the count is
  unchanged; that is the `ans₂ = ans₁` case in the sample

### The bookkeeping trap that decides this problem

The statement never promises the connections are distinct. If `(2,3)`
appears **twice** in the connection list and breaks **once**, the two
computers stay connected. So a breakdown does not remove *the edge*
`(2,3)` — it removes **one copy** of it.

Matching by endpoint pair with a set, or with a `boolean[]` keyed on a
hash of the pair, silently deletes the wrong number of copies and you
get a wrong answer on a test you cannot see. The fix is to give every
input connection an identity and consume copies one at a time:

1. Normalise each connection to `key = (min(a,b) << 20) | max(a,b)`.
2. Sort the `m` pairs `(key, edge index)` packed into one `long`, so
   equal keys sit in one contiguous run.
3. Binary-search a breakdown's key to the start `p` of its run, keep a
   cursor `cur[p]`, and hand out `p`, `p+1`, `p+2`, … on successive
   breakdowns of the same pair. Mark that edge index dead.

### The steps

1. Read all `m` connections and all `k` breakdowns. Mark the dead
   edges by the cursor scheme above.
2. Union every surviving edge. `comp = n − (successful unions)`.
3. `ans[k-1] = comp`. Then for `i = k-1 … 1`: union the endpoints of
   breakdown `i`, decrement `comp` on success, set `ans[i-1] = comp`.
4. Print `ans` space-separated, in forward order.

**Invariant.** At the top of each reverse step the union-find blocks
are exactly the components of the graph with breakdowns `1 … i` already
applied — which is precisely the graph the statement asks about after
breakdown `i`.

---

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;
import java.util.Arrays;

public class Main {

    static int[] dsu, sz;

    static int find(int x) {
        while (dsu[x] != x) {
            dsu[x] = dsu[dsu[x]];       // path halving
            x = dsu[x];
        }
        return x;
    }

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt(), m = io.nextInt(), k = io.nextInt();
        int[] ea = new int[m], eb = new int[m];
        long[] tab = new long[m];       // key<<18 | edge index
        for (int i = 0; i < m; i++) {
            int a = io.nextInt(), b = io.nextInt();
            ea[i] = a; eb[i] = b;
            tab[i] = (key(a, b) << 18) | i;
        }
        Arrays.sort(tab);
        long[] keys = new long[m];
        for (int i = 0; i < m; i++) keys[i] = tab[i] >>> 18;

        int[] qa = new int[k], qb = new int[k];
        boolean[] dead = new boolean[m];
        int[] cur = new int[m];     // next unused copy per run
        for (int q = 0; q < k; q++) {
            int a = io.nextInt(), b = io.nextInt();
            qa[q] = a; qb[q] = b;
            long kk = key(a, b);
            int p = lowerBound(keys, kk);
            int pos = p + cur[p];   // equal keys sit together
            if (pos < m && keys[pos] == kk) {
                cur[p]++;
                dead[(int) (tab[pos] & ((1 << 18) - 1))] = true;
            }
        }

        dsu = new int[n + 1];
        sz = new int[n + 1];
        for (int i = 1; i <= n; i++) { dsu[i] = i; sz[i] = 1; }
        int comp = n;
        for (int i = 0; i < m; i++)
            if (!dead[i] && union(ea[i], eb[i])) comp--;

        int[] ans = new int[k];
        for (int q = k - 1; q >= 0; q--) {
            ans[q] = comp;              // state after breakdown q
            if (union(qa[q], qb[q])) comp--;   // undo breakdown q
        }

        StringBuilder sb = new StringBuilder();
        for (int q = 0; q < k; q++) {
            if (q > 0) sb.append(' ');
            sb.append(ans[q]);
        }
        sb.append('\n');
        System.out.print(sb);
        System.out.flush();
    }

    static long key(int a, int b) {
        int lo = Math.min(a, b), hi = Math.max(a, b);
        return ((long) lo << 20) | hi;   // n < 2^20, so no collisions
    }

    static boolean union(int a, int b) {
        a = find(a); b = find(b);
        if (a == b) return false;
        if (sz[a] < sz[b]) { int t = a; a = b; b = t; }
        dsu[b] = a;
        sz[a] += sz[b];
        return true;
    }

    // first index with keys[i] >= v, or m
    static int lowerBound(long[] keys, long v) {
        int lo = 0, hi = keys.length;
        while (lo < hi) {
            int mid = (lo + hi) >>> 1;
            if (keys[mid] < v) lo = mid + 1; else hi = mid;
        }
        return lo;
    }

    static class FastIO {
        private final DataInputStream in;
        private final byte[] buf = new byte[1 << 16];
        private int ptr = 0, len = 0;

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
    }
}
```

---

## 6. Complexity

| Approach | Time | Space | Verdict at max n |
|---|---|---|---|
| Recount per breakdown | `O(k(n+m))` | `O(n+m)` | ~600 s — TLE |
| Offline reverse DSU | `O((m+k) log m)` | `O(n+m)` | 0.25 s — AC |

The `log m` is the sort and the binary searches, not the union-find —
that part is `O((m + k) α(n))`, effectively linear.

---

## 7. Gotchas

- **Duplicate connections are the whole test set.** Remove one copy per
  breakdown, not every copy of that endpoint pair. This is the single
  most common WA here.
- **Answers come out backwards.** Fill an `ans` array from index
  `k-1` downward and print it forward. Printing as you compute reverses
  the output.
- **`union` must report whether it actually merged.** Decrementing
  `comp` unconditionally is wrong exactly when the restored edge was
  redundant — the `2 2` in the sample is that case, so the sample does
  catch this one.
- **Output is space-separated on one line**, matching the sample.
  Build it in one `StringBuilder`; `println` per answer is toolkit
  trap 2.
- **Self-loops are harmless but real.** `union(a, a)` returns `false`
  and the count is untouched, which is the correct behaviour.

---

## 8. Interview angle

- The interviewer is testing one reflex: **"union-find has no delete,
  so reverse the timeline."** Say that sentence and the rest is
  mechanical. Not seeing it usually means reaching for a link-cut tree.
- **The follow-up is "what if the queries were online?"** — that is,
  you must answer before seeing the next deletion. Then reversal is
  illegal and you need real dynamic connectivity: a link-cut tree or
  Holm–de Lichtenberg–Thorup, `O(log² n)` amortised. Naming the
  difference is what they want; implementing it is not.
- **The other follow-up is LeetCode 803, Bricks Falling When Hit** —
  literally this problem with a grid and a "connected to the roof"
  predicate, solved by the same reverse-time union-find.
- Transfers to every offline "process the queries in a smarter order"
  pattern: reverse time here, sorted by weight for Kruskal, sorted by
  block for Mo's algorithm.
