# 18. Stack Weights

> **CSES 2425** · [Task page](https://cses.fi/problemset/task/2425)
> **Difficulty** ★★★★☆ · **Pattern** Suffix-sum dominance, lazy segtree
> **LeetCode cousin** none — pure CP (the structure half is 699,
> Falling Squares)
> **Harness** FastIO required — 2·10⁵ moves in, 2·10⁵ lines out

---

## 1. The problem

There are `n` coins numbered `1 … n`. Their weights are unknown, but
coin `i` is strictly heavier than coin `i-1`. Two stacks, left and
right, start empty. Each of `n` moves puts one coin onto one stack and
coins are never removed. After every move, say which stack is heavier
— or that it cannot be known from the ordering alone.

**Input** — line 1: `n`. Then `n` lines `c s`: put coin `c` on stack
`s`, where `s = 1` is left and `s = 2` is right.

**Output** — `n` lines: `>` if the left stack is heavier, `<` if the
right stack is heavier, `?` if it cannot be determined.

| Quantity | Bound |
|---|---|
| `n` | `1 ≤ n ≤ 2·10⁵` |
| `c` | each coin is placed exactly once |
| Time limit | 1.00 s |
| Memory limit | 512 MB |

**Example**

```
Input        Output
3            >
2 1          <
3 2          ?
1 1
```

After move 3 the left stack holds `{1, 2}` and the right holds `{3}`.
Weights `(2, 3, 4)` make the left heavier (`5 > 4`); weights
`(1, 2, 5)` make the right heavier (`3 < 5`). Both respect the
ordering, so the honest answer is `?`.

---

## 2. What is really being asked

**Classify it first: this is a range-query problem in a costume, glued
to one non-obvious observation.** The machinery is the lazy segment
tree from [05 — Range Queries]; the content is the observation that
turns an infinite family of inequalities into a finite one. Name both
halves and the problem stops being scary.

**Strip the story.** Give coin `i` a sign `d_i`: `+1` on the left,
`−1` on the right, `0` while unplaced. The left stack is heavier
exactly when `Σ d_i · w_i > 0`. The question is whether that holds for
**every** weight vector with `0 < w_1 < w_2 < … < w_n`.

**That is a "for all" over a continuum, which you cannot enumerate.**
The move that fixes it is a change of variables from *weights* to
*gaps*. Write `g_1 = w_1` and `g_j = w_j − w_{j-1}`. The ordering
constraint says exactly `g_j > 0` for every `j`, and now the gaps are
**free and independent** — any positive values at all describe a legal
weight vector.

**Rewriting in the gap basis makes the answer read off.** Gap `g_j` is
part of `w_i` for every `i ≥ j`, so its coefficient in the total is
the **suffix sum** `S_j = d_j + d_{j+1} + … + d_n`. With the `g_j`
free and positive, the sign of `Σ g_j S_j` is decided by the signs of
the `S_j` alone — nothing else survives.

---

## 3. Brute force

**The honest first idea.** After each move, try weight vectors. Do the
left and right totals ever flip? But the weights are real numbers, so
"try them all" is not a finite plan, and sampling gives you no proof —
you can only ever discover `?`, never confirm `>`.

**The second idea — a feasibility test.** After each move, ask a
linear-programming solver: is there a `w` with `w_1 > 0`,
`w_i > w_{i-1}`, and `Σ d_i w_i ≤ 0`? Run it twice, once per
direction, and you have the answer. Correct, and completely out of
scale: `n` LPs of `n` variables each, on a 1-second limit.

**The third idea, and the one to quote.** Once you have the suffix-sum
criterion, just recompute it from scratch after every move: rebuild
`S_1 … S_n` in one backward pass, scan for the minimum and maximum.

**Cost.** Time `O(n²)`, space `O(n)`.

```
n = 2·10⁵   ⇒   n² = 4 × 10¹⁰ operations
Java does ~10⁸ simple ops/s   ⇒   ~400 s   ⇒   TLE (limit 1.00 s)
```

**Read it as:** the criterion is already cheap to *state*; what is
expensive is re-deriving it `n` times. All that is missing is a
structure that keeps the min and max of `S` up to date under an
update, instead of recomputing them.

---

## 4. Optimal approach

**Build the observation out of small cases first.** Each line below is
a complete position; work out by hand who must win.

```
  left {2}        right {}       obvious: '>'
  left {3}        right {2}      w₃ > w₂, so '>'
  left {3}        right {1,2}    w₃ vs w₁+w₂  — 4 vs 3, or 2.5 vs 3
                                 both legal, so '?'
  left {2,3}      right {1}      every coin beats coin 1, so '>'
```

The pattern in those four lines is not about totals, it is about
**who owns the heavy end**:

```
   S_j  =  (left coins numbered ≥ j)  −  (right coins numbered ≥ j)

   left is definitively heavier
        ⇔  S_j ≥ 0 for every j, and S_j > 0 for some j
```

**Read it as:** left wins for sure exactly when, for *every* cut-off
`j`, the left stack holds at least as many of the coins `j … n` as the
right does — and strictly more for at least one cut-off.

- `S_j` — the suffix sum of the signs from `j` to `n`
- a cut-off `j` — "look only at the `n − j + 1` heaviest coins"

**Why that is forced, in one line of algebra.** With
`w_i = g_1 + … + g_i` and every `g_j > 0`:

```
Σ d_i w_i  =  Σ_i d_i (g_1 + … + g_i)  =  Σ_j g_j · S_j
```

**Read it as:** regroup the double sum by gap instead of by coin; gap
`g_j` is charged once to each coin numbered `j` or higher, so it comes
out multiplied by the suffix sum `S_j`.

- `Σ` — sum over the stated index
- `g_j` — the weight gap between coin `j-1` and coin `j`, always `> 0`

If every `S_j ≥ 0` with one strictly positive, the sum is positive for
*any* positive gaps, so `>`. If some `S_j > 0` and some `S_k < 0`,
make `g_j` enormous to force `>` or `g_k` enormous to force `<`, so
`?`. Nothing else is possible.

**The sample's final position**, left `{1, 2}`, right `{3}`:

```
   i  :     1     2     3
   d  :    +1    +1    −1
   S  :     1     0    −1
            ▲            ▲
            │            └─ among the heaviest coin, right leads
            └─ among all coins, left leads
   the signs disagree   ⇒   '?'
```

**The update is a prefix range-add.** Putting coin `c` on the left adds
`+1` to `d_c`, which adds `+1` to `S_j` for every `j ≤ c` — the prefix
`[1, c]`. Right stack: `−1` on the same prefix. And the query is just
the global minimum and maximum of `S`.

**The algorithm, in steps.**

1. Keep `S_1 … S_n` in a segment tree storing per-node `min`, `max`
   and a pending `add`. Everything starts at zero.
2. Move `(c, s)`: range-add `+1` (left) or `−1` (right) on `[1, c]`.
3. Read `lo = min S`, `hi = max S` from the root.
4. `lo < 0 and hi > 0` ⇒ `?`; else `lo ≥ 0` ⇒ `>`; else `<`.

**Why step 4 is exhaustive.** `lo = hi = 0` would mean every `S_j = 0`,
hence every `d_j = S_j − S_{j+1} = 0` — no coin placed at all. After
at least one move that is impossible, so the three branches cover
every reachable state.

**Invariant.** After `k` moves the tree holds the exact suffix sums of
the current sign vector, and the root's `min`/`max` are the extreme
values of that vector.

---

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;

public class Main {

    static int[] mn, mx, lz;

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt();
        mn = new int[4 * n];
        mx = new int[4 * n];
        lz = new int[4 * n];
        StringBuilder sb = new StringBuilder(n * 2);
        for (int q = 0; q < n; q++) {
            int c = io.nextInt();
            int s = io.nextInt();
            // coin c flips S_j for every j <= c
            update(1, 1, n, c, s == 1 ? 1 : -1);
            int lo = mn[1], hi = mx[1];
            sb.append(lo < 0 && hi > 0 ? '?' : lo >= 0 ? '>' : '<');
            sb.append('\n');
        }
        io.print(sb);
        io.flush();
    }

    // range-add v on the prefix [1, qr]
    static void update(int nd, int l, int r, int qr, int v) {
        if (l > qr) return;
        if (r <= qr) {
            mn[nd] += v; mx[nd] += v; lz[nd] += v;
            return;
        }
        int m = (l + r) >>> 1;
        update(nd << 1, l, m, qr, v);
        update(nd << 1 | 1, m + 1, r, qr, v);
        mn[nd] = Math.min(mn[nd << 1], mn[nd << 1 | 1]) + lz[nd];
        mx[nd] = Math.max(mx[nd << 1], mx[nd << 1 | 1]) + lz[nd];
    }

    // ---------- harness (00-Java-Toolkit.md §3) ----------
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
            int v = 0;
            while (c >= '0') { v = v * 10 + c - '0'; c = read(); }
            return neg ? -v : v;
        }

        void print(Object o) { sb.append(o); }

        void flush() {
            System.out.print(sb);
            System.out.flush();
        }
    }
}
```

The tree never pushes its lazy tag down. It does not need to: the tag
means "add this to my whole subtree", and both `min` and `max` are
translation-equivariant, so a parent can fold its own tag in on the
way back up.

---

## 6. Complexity

| Approach | Time | Space | Verdict at n = 2·10⁵ |
|---|---|---|---|
| LP feasibility per move | superlinear per move | `O(n)` | absurd |
| Rebuild suffix sums | `O(n²)` | `O(n)` | ~400 s, TLE |
| Lazy segment tree | `O(n log n)` | `O(n)` | ~0.08 s, AC |

`n log n = 2·10⁵ × 18 ≈ 3.6·10⁶` node visits, and each visit is three
`int` operations — the reason this fits inside 1 second with room to
spare.

---

## 7. Gotchas

- **`S` is a suffix sum, so the update is a *prefix* range-add.**
  Placing coin `c` touches `S_1 … S_c`, not `S_c … S_n`. Reversing
  this is the bug that passes the sample and fails everything else.
- **`>` means the left stack, and left is `s = 1`.** Two conventions to
  keep straight under pressure; write them down before coding.
- **Order the three-way test carefully.** Check `?` first
  (`lo < 0 && hi > 0`), then `lo >= 0` for `>`, then `<`. Testing
  `hi > 0` first reports `>` for a genuinely ambiguous position.
- **Never `println` per move.** 2·10⁵ writes to `System.out` is a TLE
  on its own (trap 2 of 00-Java-Toolkit.md) — one `StringBuilder`, one
  flush.
- **`int` is enough for `S_j`** — it is bounded by `n = 2·10⁵` — but
  the tree arrays must be `4n`, not `2n`, or you index past the end
  for non-power-of-two `n`.
- **Strict positivity of the weights is load-bearing.** It is what
  makes `g_1 = w_1 > 0` and therefore lets `S_1` count like every
  other suffix. If the statement allowed `w_1 = 0`, the `j = 1` term
  would drop out of the criterion.

---

## 8. Interview angle

- **The probe is the change of basis.** "True for every valid weight
  assignment" is unanswerable while you think in weights, and trivial
  once you think in gaps. That move — summation by parts / Abel
  summation — is the transferable idea; the segment tree is the part
  you could look up.
- **Say the dominance sentence out loud.** "Left wins iff left has at
  least as many of the top `k` coins as right, for every `k`." An
  interviewer will accept that as the solution before you describe any
  data structure, because it is checkable by hand.
- **The follow-up is removals**: coins may also be taken off a stack.
  The criterion is untouched and the update is the same prefix
  range-add with the opposite sign — which is exactly why the segment
  tree beats any clever incremental counter. Push further and they ask
  *how many* weight assignments favour the left, turning a sign
  question into a counting question over the `g_j`.
- **Transfers to** LeetCode 699 (Falling Squares — lazy range update
  with a max query), 307 (Range Sum Query Mutable), and the
  summation-by-parts trick that also powers "sum over all subarrays"
  contribution arguments.
