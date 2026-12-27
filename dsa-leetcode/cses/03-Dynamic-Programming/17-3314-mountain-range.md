# 17. Mountain Range

> **CSES 3314** · [Task page](https://cses.fi/problemset/task/3314)
> **Difficulty** ★★★★☆ · **Pattern** Monotonic stack + range-max DP
> **LeetCode cousin** Longest Increasing Subsequence II — LC 2407
> **Harness** BufferedReader is fine (FastIO shown, per toolkit §3)

## 1. The problem

`n` mountains stand in a row with heights `h₁ … hₙ`. You pick a
starting mountain and then glide repeatedly. A glide from `a` to `b`
is legal when `a` is strictly taller than `b` **and** strictly taller
than every mountain between them. Maximise the number of distinct
mountains you visit (the start counts as one).

**Input.** Line 1: `n`. Line 2: `n` integers `h₁ … hₙ`.

**Output.** One integer — the most mountains you can visit.

| Quantity | Bound |
|---|---|
| `n` | `1 ≤ n ≤ 2·10⁵` |
| `hᵢ` | `1 ≤ hᵢ ≤ 10⁹` |
| Time limit | 1.00 s |
| Memory limit | 512 MB |

**Example.**

```
Input:
10
20 15 17 35 25 40 12 19 13 12

Output:
5
```

The chain `40 → 35 → 20 → 17 → 15` (indices `5 → 3 → 0 → 2 → 1`)
visits five mountains, and nothing longer exists.

## 2. What is really being asked

**Heights only ever go down.** Every legal glide lands on something
strictly shorter, so a route is a strictly decreasing sequence of
heights. That kills any worry about cycles: the legal moves form a
**DAG**, and the question is the longest path in it.

**The move set is an interval, not a set of jumps.** Fix a mountain
`i`. Walk right until you hit the first mountain that is at least as
tall as `i` — call its index `R(i)`. Everything strictly between `i`
and `R(i)` is shorter than `h[i]` and unblocked, so `i` reaches *all*
of it. Same story to the left with `L(i)`. So the reachable set from
`i` is one contiguous window `[L(i)+1, R(i)−1]` minus `i` itself.

**That turns the DP transition into a range maximum.** `dp[i]` is one
plus the best `dp` inside that window. Two classic tools compose:
a **monotonic stack** to find `L` and `R` in `O(n)`, and a **segment
tree** to answer "max `dp` on a range" while the `dp` array is still
being filled in.

**It is not LIS.** A decreasing subsequence may skip a taller element;
here a taller element is a wall. Drop the visibility rule and the
answer collapses to the longest strictly decreasing subsequence.

## 3. Brute force

**The honest first idea.** Build the reachability graph explicitly:
for every ordered pair `(a, b)` check `h[a] > h[b]` and scan the
mountains between them for a blocker. Then memoise the longest path
with a DFS over that graph.

**Cost.** Building the graph is `O(n³)` naively, `O(n²)` if you sweep
the running maximum as `b` moves away from `a`. The DFS afterwards is
`O(n²)` because the graph has that many edges.

```
n = 2·10⁵  ⇒  n² = 4·10¹⁰ edge checks
Java does ~10⁸ simple ops/s  ⇒  ~400 s  ⇒  TLE (limit 1.00 s)
```

Memory is worse: `4·10¹⁰` edges cannot be stored at all. Even
`n = 5000` — the size where `O(n²)` is normally fine — only works
because the edge list stays implicit.

## 4. Optimal approach

**The reachable window.** For mountain `i`, the two blockers are the
nearest mountain on each side that is **at least as tall** (ties block,
because the glide needs a strict drop):

```
        L(i)                i                 R(i)
         |                  |                  |
    ─────┴──────────────────┴──────────────────┴─────
       ≥ h[i]   < h[i] ...  h[i]  ... < h[i]   ≥ h[i]
         ^      \_______________________/       ^
      blocker      i glides to ANY of these  blocker
```

**Invariant.** `dp[i]` = length of the longest route that *starts* at
mountain `i`, and it is finalised only after every mountain strictly
shorter than `i` has been finalised.

The DP, stated flat:

| Piece | Definition |
|---|---|
| State | `dp[i]` = longest route starting at mountain `i` |
| Transition | `dp[i] = 1 + max dp[j]`, `j ∈ [L+1, R−1] \ {i}` |
| Base case | window empty ⇒ `dp[i] = 1` (you land nowhere) |
| Answer | `max dp[i]` over all `i` — **not** a fixed cell |
| Order | mountains sorted by height, **shortest first** |

**Why that order works.** Every `j` inside `i`'s window satisfies
`h[j] < h[i]` strictly, so processing by increasing height guarantees
every value the transition reads is already final. Equal heights never
appear in each other's windows, so their relative order is irrelevant.

The steps:

1. One left-to-right monotonic stack (pop while the top is *strictly*
   shorter) gives `L(i)` for every `i` in `O(n)`.
2. The mirror sweep right-to-left gives `R(i)`.
3. Sort the indices by height ascending. Pack `(height, index)` into
   one `long` so no boxing happens — toolkit §4.2.
4. Keep a segment tree over positions `0 … n−1` holding `dp`, all
   zeros at the start. For each `i` in height order, query the two
   half-windows `[L+1, i−1]` and `[i+1, R−1]`, set
   `dp[i] = 1 + max(…)`, and point-update position `i`.
5. Track the running maximum — that is the answer.

**The sample, filled in.** Indices are 0-based; `R = 10` means "no
blocker to the right".

```
i      0    1    2    3    4    5    6    7    8    9
h     20   15   17   35   25   40   12   19   13   12
L     -1    0    0   -1    3   -1    5    5    7    8
R      3    2    3    5    5   10    7   10   10   10
dp     3    1    2    4    1    5    1    3    2    1
```

Read a few rows out loud. Mountain `1` (height 15) is walled in by
`20` on the left and `17` on the right, so its window is empty and
`dp = 1`. Mountain `3` (height 35) owns the window `[0, 4]`, whose
best `dp` is `dp[0] = 3`, so `dp[3] = 4`. Mountain `5` (height 40) has
no blocker at all: its window is the whole row, the best inside is
`dp[3] = 4`, so `dp[5] = 5` — the answer.

The fill order is by height: `12, 12, 13, 15, 17, 19, 20, 25, 35, 40`,
i.e. indices `6, 9, 8, 1, 2, 7, 0, 4, 3, 5`. Note `dp[8]` reads
`dp[9]`, and `9` (height 12) is indeed processed first.

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;
import java.util.Arrays;

public class Main {

    static int size;
    static int[] tree;

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt();
        int[] h = new int[n];
        for (int i = 0; i < n; i++) h[i] = io.nextInt();

        int[] lo = new int[n];   // last j < i with h[j] >= h[i]
        int[] hi = new int[n];   // first j > i with h[j] >= h[i]
        int[] st = new int[n];
        int top = 0;
        for (int i = 0; i < n; i++) {
            while (top > 0 && h[st[top - 1]] < h[i]) top--;
            lo[i] = top == 0 ? -1 : st[top - 1];
            st[top++] = i;
        }
        top = 0;
        for (int i = n - 1; i >= 0; i--) {
            while (top > 0 && h[st[top - 1]] < h[i]) top--;
            hi[i] = top == 0 ? n : st[top - 1];
            st[top++] = i;
        }

        long[] ord = new long[n];        // height high, index low
        for (int i = 0; i < n; i++)
            ord[i] = ((long) h[i] << 20) | i;
        Arrays.sort(ord);                // shortest -> tallest

        size = 1;
        while (size < n) size <<= 1;
        tree = new int[2 * size];

        int best = 0;
        for (int k = 0; k < n; k++) {
            int i = (int) (ord[k] & 0xFFFFF);
            int a = query(lo[i] + 1, i - 1);
            int b = query(i + 1, hi[i] - 1);
            int dp = 1 + Math.max(a, b);
            update(i, dp);
            if (dp > best) best = dp;
        }
        io.println(best);
        io.flush();
    }

    static void update(int p, int v) {
        p += size;
        tree[p] = v;
        for (p >>= 1; p > 0; p >>= 1)
            tree[p] = Math.max(tree[2 * p], tree[2 * p + 1]);
    }

    // max on [l, r]; 0 when the range is empty
    static int query(int l, int r) {
        int res = 0;
        if (l > r) return res;
        for (l += size, r += size + 1; l < r; l >>= 1, r >>= 1) {
            if ((l & 1) == 1) res = Math.max(res, tree[l++]);
            if ((r & 1) == 1) res = Math.max(res, tree[--r]);
        }
        return res;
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

## 6. Complexity

| Approach | Time | Space | Verdict at max n |
|---|---|---|---|
| Pairwise graph + memo DFS | `O(n²)` | `O(n²)` edges | TLE and MLE |
| Stack + sort + segment tree | `O(n log n)` | `O(n)` | ~0.2 s, AC |

The `log n` is the sort plus `2n` segment-tree walks of depth 18 — all
primitive-array work, so the toolkit's `10⁸` ops/s budget applies.

## 7. Gotchas

- **Ties block.** The blocker test is `h[j] ≥ h[i]`, so the stack pops
  only while the top is *strictly* shorter. Use `<` there. Flip it to
  `≤` and `[5, 5]` wrongly becomes a two-mountain route.
- **Never `dp[m]` of the window maximum.** A tempting shortcut is
  "jump to the tallest mountain in the window, it reaches everything
  else". With duplicate heights that is false — on `[5,1,2,5,3,2,1]`
  the *left* tallest is worse than the right one. Query the range.
- **The answer is a maximum over all cells,** not `dp[0]` or `dp[n-1]`.
  You get to choose the start.
- **Pack, do not box.** `Integer[]` with a comparator boxes `2·10⁵`
  elements (toolkit trap 4). `((long) h << 20) | i` keeps the sort on
  primitives; 20 bits holds any index `< 2·10⁵`. Heights reach `10⁹`
  but are only compared, never summed, so `int[] h` is safe — the
  packed key is the one thing that must be `long`.
- **`n = 1`** must print `1`: `size = 1`, both queries empty. It falls
  out correctly, but test it rather than assume it.

## 8. Interview angle

- An interviewer will push on **"why is a segment tree needed at all?"**
  The answer is the dependency order: `dp` is read on ranges while it
  is still being written, so you need a structure that supports point
  update and range max. Offer the monotonic-stack-only variant and let
  them find the duplicate-height counterexample with you.
- The natural follow-up is **"reconstruct the route, not just the
  length"** — store the argmax alongside each range query (a segment
  tree over packed `(dp, index)` longs) and walk the parent chain back.
- Second follow-up: **"heights can now repeat and equal heights are
  glidable"**. That single word change makes ties non-blocking and the
  whole `L`/`R` computation flips to strict comparisons — good test of
  whether you understand the stack or memorised it.
- Transfers directly to **LC 2407 Longest Increasing Subsequence II**
  (`dp[i] = 1 + range max over a value window`) and to **LC 2289**,
  where a monotonic stack carries a DP value through the pops.
