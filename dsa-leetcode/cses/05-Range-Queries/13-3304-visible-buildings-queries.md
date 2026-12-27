# 13. Visible Buildings Queries

> **CSES 3304** · [Task page](https://cses.fi/problemset/task/3304)
> **Difficulty** ★★★★★ · **Pattern** Monotonic stack + offline BIT sweep
> **LeetCode cousin** Number of Visible People in a Queue (LC 1944) —
> the same monotonic stack, without the range-query wrapper
> **Harness** FastIO required

---

## 1. The problem

`n` buildings stand in a row with heights `h₁ … hₙ`. Looking from the
left, a building is **visible** if it is strictly taller than every
building before it. Answer `q` independent queries: restricted to the
window `[a, b]`, how many buildings are visible?

**Input.** Line 1: `n` and `q`. Line 2: `n` integers `h₁ … hₙ`. Then
`q` lines, each a pair `a b`.

**Output.** One line per query.

**Constraints.**

| Quantity | Bound |
|---|---|
| `n` | `1 ≤ n ≤ 10⁵` |
| `q` | `1 ≤ q ≤ 2·10⁵` |
| `hᵢ` | `1 ≤ hᵢ ≤ 10⁹` |
| `a, b` | `1 ≤ a ≤ b ≤ n` |
| Time / memory | 1.00 s · 512 MB |

**Example.**

```
Input
5 3
4 1 2 2 3
1 5
2 5
3 4

Output
1
3
1
```

From position 1 the `4` hides everything → `1`. From position 2 the
window is `[1,2,2,3]`: `1` is first, `2` beats it, the second `2` is
*not* strictly taller, `3` beats both → `3`. The window `[2,2]` shows
only its first element → `1`.

---

## 2. What is really being asked

**"Visible" is a per-element property, not a window property.** The
naive reading says the answer depends on the whole window, so each
query needs its own scan. It does not. Ask instead: *for a fixed
building `j`, which windows show it?*

**Building `j` is visible in `[a, b]` exactly when nothing in
`[a, j−1]` is at least as tall.** Define `pge[j]` — previous
greater-or-equal — as the largest index `i < j` with `hᵢ ≥ hⱼ`, or `0`
if none exists. Then:

```
j is visible in [a, b]   ⇔   a ≤ j ≤ b   and   pge[j] < a
```

**Read it as:** the nearest tall-enough blocker to the left of `j`
must fall outside the window, otherwise it hides `j`.

- `pge` uses `≥`, not `>`: an equal-height building blocks, which is
  why the second `2` in the sample does not count
- `pge[j] = 0` means `j` is visible from the very start of the array

**That turns the whole problem into 2D dominance counting.** Each
building is a point `(j, pge[j])`; each query is a rectangle "count
points with `a ≤ j ≤ b` and `pge[j] ≤ a − 1`". Two constraints, both
one-sided in a useful direction.

**Why the cheaper structures fail.** A sparse table gives range maxima
but cannot count prefix maxima. A merge-sort tree answers "how many
values below `x`" in a range, but the threshold here is the *window's
own* running maximum, not a fixed `x`. Mo's algorithm can add an
element on the right with a stack but cannot undo one on the left in
`O(1)`, so the standard add/remove contract breaks. What does work is
a **Fenwick tree swept offline**, because the second constraint only
ever *loosens* as `a` grows.

---

## 3. Brute force

**The honest first idea.** For each query, walk the window with a
running maximum.

```java
int cnt = 0, mx = 0;
for (int j = a; j <= b; j++)
    if (h[j] > mx) { mx = h[j]; cnt++; }
```

**Cost.** Time `O(n·q)`, space `O(n)`.

```
n = 10⁵, q = 2·10⁵  ⇒  n·q = 2·10¹⁰ comparisons
Java ≈ 10⁸ simple ops/s  ⇒  ≈ 200 s  ⇒  TLE (limit 1.00 s)
```

**Read it as:** `2·10⁵` queries over a `10⁵`-wide array, with every
query allowed to span the whole row, is 200× over budget.

- the loop itself is optimal for a *single* query — the waste is that
  overlapping windows recompute the same prefix maxima

**The near-miss worth naming.** Precompute the answer for every prefix
`[1, b]`, then try to subtract. It does not work: removing the front of
a window can *reveal* buildings that were hidden, so the answer is not
a difference of prefix answers. Visibility is not decomposable that
way, and saying so out loud saves five minutes at a whiteboard.

---

## 4. Optimal approach

**Step one: compute `pge` with a monotonic stack.** Keep a stack of
indices whose heights are non-increasing. Before pushing `j`, pop
everything strictly shorter than `hⱼ`; whatever remains on top is the
nearest blocker.

```
index   1    2    3    4    5
h       4    1    2    2    3

j=1  stack []          no blocker      pge 0   push 1
j=2  stack [1]  4 ≥ 1  blocker is 1    pge 1   push 2
j=3  pop 2 (1<2), 4≥2  blocker is 1    pge 1   push 3
j=4  stack [1,3] 2 ≥ 2 blocker is 3    pge 3   push 4
j=5  pop 4 (2<3), pop 3 (2<3), 4≥3     pge 1   push 5

pge     0    1    1    3    1
```

**Read it as:** each index is pushed once and popped at most once, so
the whole pass is `O(n)` despite the inner `while`.

- popping on `h[top] < h[j]` keeps the stack non-increasing
- the `<` here is what makes `pge` use `≥`, and that is the sample's
  tie-breaking rule

Check the queries against the rule `pge[j] < a`:

```
[1,5] : j=1 (0<1) ✓  others have pge ≥ 1          -> 1
[2,5] : j=2 ✓  j=3 ✓  j=4 (3<2 false) ✗  j=5 ✓    -> 3
[3,4] : j=3 (1<3) ✓  j=4 (3<3 false) ✗            -> 1
```

**Step two: sweep `a` from 1 to `n` with a Fenwick tree.** Keep a BIT
over positions where position `j` holds `1` once `pge[j] < a` has
become true. Since `pge[j] < a` can only *start* being true as `a`
grows, every position is switched on exactly once and never off.

```
a = 1 : activate all j with pge[j] = 0   ->  {1}
a = 2 : activate all j with pge[j] = 1   ->  {1,2,3,5}
a = 3 : activate all j with pge[j] = 2   ->  {1,2,3,5}   (none new)
a = 4 : activate all j with pge[j] = 3   ->  {1,2,3,4,5}
        answer(a,b) = pref(b) − pref(a−1)
```

**Read it as:** at the moment the sweep reaches left endpoint `a`, the
BIT contains exactly the buildings that no window starting at `a` can
have blocked, so a plain range-sum finishes the job.

- `pref(a−1)` removes the activated positions that lie *before* the
  window — they are active but out of range
- queries must be bucketed by their `a` and answered during the sweep;
  this is what "offline" means here

**The steps.**

1. Read `h`, compute `pge[1..n]` with the monotonic stack.
2. Bucket positions by `pge` value and queries by their left endpoint
   `a`, using intrusive `head`/`next` int arrays — no `ArrayList`,
   no boxing (Traps 6 and 7).
3. For `a = 1 … n`: first `add(j)` for every `j` with
   `pge[j] = a − 1`, then answer every query whose left endpoint is
   `a` as `pref(b) − pref(a−1)`.
4. Print the answers in original query order.

**Invariant.** When the sweep is at `a`, the BIT holds exactly
`{ j : pge[j] < a }`, so the range sum over `[a, b]` counts precisely
the buildings visible in that window.

---

## 5. Java solution

**Index convention.** Buildings are **1-indexed** (`h[1..n]`,
`pge[1..n]`) and the Fenwick tree is **1-indexed** with slot `0`
unused — mandatory, since `0 & -0 = 0` makes the update loop spin.
Queries are stored **0-indexed** (`qa[t]`, `qb[t]`, `ans[t]`) because
they are just a list, and they never index the tree. `head` is indexed
by a `pge` *value* in `0..n−1`, which is why it has length `n + 1`.

```java
import java.io.DataInputStream;
import java.io.IOException;
import java.util.Arrays;

public class Main {

    static int n;
    static int[] bit;

    static void add(int i) {
        for (; i <= n; i += i & -i) bit[i]++;
    }

    static int pref(int i) {
        int s = 0;
        for (; i > 0; i -= i & -i) s += bit[i];
        return s;
    }

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        n = io.nextInt();
        int q = io.nextInt();
        int[] h = new int[n + 1];
        for (int i = 1; i <= n; i++) h[i] = io.nextInt();

        // pge[j] = last i < j with h[i] >= h[j], else 0
        int[] pge = new int[n + 1];
        int[] st = new int[n + 1];
        int top = 0;
        for (int j = 1; j <= n; j++) {
            while (top > 0 && h[st[top - 1]] < h[j]) top--;
            pge[j] = top > 0 ? st[top - 1] : 0;
            st[top++] = j;
        }

        // bucket positions by pge value (intrusive linked lists)
        int[] head = new int[n + 1];     // 0 terminates
        int[] nxt = new int[n + 2];
        for (int j = n; j >= 1; j--) {
            nxt[j] = head[pge[j]];
            head[pge[j]] = j;
        }

        int[] qa = new int[q], qb = new int[q];
        for (int t = 0; t < q; t++) {
            qa[t] = io.nextInt();
            qb[t] = io.nextInt();
        }
        int[] qhead = new int[n + 2];
        int[] qnext = new int[q];
        Arrays.fill(qhead, -1);          // -1 terminates
        for (int t = q - 1; t >= 0; t--) {
            qnext[t] = qhead[qa[t]];
            qhead[qa[t]] = t;
        }

        bit = new int[n + 1];
        int[] ans = new int[q];
        for (int a = 1; a <= n; a++) {
            // everything blocked only by index a-1 is now free
            for (int j = head[a - 1]; j != 0; j = nxt[j]) add(j);
            for (int t = qhead[a]; t != -1; t = qnext[t])
                ans[t] = pref(qb[t]) - pref(a - 1);
        }
        for (int t = 0; t < q; t++) io.println(ans[t]);
        io.flush();
    }

    // ---------- reusable harness (00-Java-Toolkit.md §3) ----------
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

        void flush() {
            System.out.print(sb);
            System.out.flush();
        }
    }
}
```

---

## 6. Complexity

| Approach | Time | Space | Verdict at max n |
|---|---|---|---|
| Rescan each window | `O(n·q)` | `O(n)` | 200 s — TLE |
| Segment tree, online | `O(q log² n)` | `O(n)` | ~0.7 s — tight |
| **Stack + offline BIT** | `O((n + q) log n)` | `O(n + q)` | ~0.15 s |

The monotonic stack is `O(n)` amortised, the bucketing is `O(n + q)`,
and each activation or query costs one `log₂n ≈ 17` walk — about
`5·10⁶` array touches for the whole run.

---

## 7. Gotchas

- **`pge` must use `≥`, not `>`.** Equal heights block: in the sample
  the second `2` is invisible. A strict `>` passes query `[1,5]` and
  fails `[3,4]`, which is exactly the kind of bug the sample catches
  only if you actually run it.
- **Prefix answers cannot be subtracted.** `ans(1,b) − ans(1,a−1)` is
  wrong, because chopping the front of a window reveals buildings. If
  you find yourself reaching for that, re-read section 3.
- **The sweep activates on `pge[j] == a − 1`, not `pge[j] == a`.** The
  condition is `pge[j] < a`, so the positions unlocked at left endpoint
  `a` are the ones whose blocker sits at index `a − 1`.
- **Do not bucket with `ArrayList<Integer>`.** `3·10⁵` boxed objects
  in the hot path is Trap 6; intrusive `head`/`next` `int[]` lists cost
  two array writes and no allocation.
- **Answer offline, in bucket order, then print in input order.** Keep
  an `ans[q]` array — printing as you sweep reorders the output.
- **`int` suffices throughout.** Counts are bounded by `n = 10⁵` and
  heights fit an `int`; nothing is summed across queries.

---

## 8. Interview angle

- **The probe is the reframing.** "Instead of asking what a window
  shows, I ask which windows show a given building" is the entire
  insight; `pge` and the BIT are textbook once that sentence exists.
  Interviewers grade the sentence, not the Fenwick code.
- **Expect "can you answer online?"** Yes, with a segment tree that
  stores, per node `v`, the range max `mx[v]` plus
  `suf[v] = f(right(v), mx[left(v)])` — the visible count of the right
  half given the left half's maximum. Then
  `f(v, x) = f(right(v), x)` when `mx[left(v)] ≤ x`, else
  `f(left(v), x) + suf[v]`, a single `O(log n)` descent. Decompose
  `[a, b]` left to right, threading the running max between canonical
  nodes: `O(log² n)` per query, no offline pass.
- **Expect "now the heights change".** The offline sweep dies
  immediately — `pge` is global. The online segment tree survives
  point updates at `O(log² n)` rebuild cost per touched node. Knowing
  which solution breaks under updates is the senior distinction.
- **Transfers to LC 1944** (the same monotonic stack, whole-array
  version) and to the general offline-sweep pattern behind LC 315 and
  every "count points in a rectangle" problem.
