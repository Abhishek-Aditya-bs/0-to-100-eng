# 24. Bit Inversions

> **CSES 1188** · [Task page](https://cses.fi/problemset/task/1188)
> **Difficulty** ★★★★☆ · **Pattern** Segment tree with a merge node
> **LeetCode cousin** Longest Substring of One Repeating Char (2213)
> **Harness** FastIO required

---

## 1. The problem

You are given a bit string of length `n`. Then `m` times, a position
is named and that single bit is inverted (`0 ↔ 1`). **After each
inversion**, print the length of the longest run of identical bits
currently in the string.

**Input** — line 1: the bit string. Line 2: `m`. Line 3: `m`
positions `x₁ … x_m`, one per inversion.

**Output** — `m` integers, the longest run after each inversion.

| Quantity | Bound |
|---|---|
| `n` | `1 ≤ n ≤ 2·10⁵` |
| `m` | `1 ≤ m ≤ 2·10⁵` |
| `xᵢ` | `1 ≤ xᵢ ≤ n`, 1-based |
| Time limit | 1.00 s |

**Example**

```
Input                 Output
001011                4 2 3
3
3 2 5
```

`001011` → flip bit `3` → `000011`, longest run `0000` = `4`. → flip
bit `2` → `010011`, the longest runs are `00` and `11`, both `2`. →
flip bit `5` → `010001`, the run `000` gives `3`.

---

## 2. What is really being asked

**Classification first.** The bit string is scenery. This is a
**point-update segment tree whose merge does real work** — it belongs
squarely in [05 — Range Queries](../05-Range-Queries/), next to
*Dynamic Range Minimum Queries*, and has nothing to do with the string
machinery in
[08 — String Algorithms](../08-String-Algorithms/). What changes is
the node: instead of a sum or a minimum, each node stores enough about
its segment that two nodes can be glued.

**One flip does very little damage — locally.** A run boundary exists
between positions `i` and `i+1` exactly when those bits differ.
Inverting position `x` can only toggle the boundary on its left and
the boundary on its right. Two bits of the boundary structure change;
everything else is untouched.

```
 001011   boundaries after 2, 3, 4  ⇒ runs 00 | 1 | 0 | 11
 flip 3
 000011   boundaries after 4        ⇒ runs 0000 | 11
```

**But the answer is global, and that is the trap.** The flip above
*merged* three runs into one. A different flip *splits* a long run in
two, and then the new maximum is some run elsewhere in the string that
you never touched. So you cannot patch a single `best` variable — you
need a structure that can answer "what is the largest run length now?"
while lengths are being **deleted**, not just inserted.

**Two honest answers.** Keep the multiset of run lengths in a balanced
tree and re-query the maximum, or push the whole question into a
segment tree where the maximum is recomputed by merging on the way up.
The second is all primitive arrays, so it is the one to write in Java.

---

## 3. Brute force

**The honest first idea.** After each flip, scan the whole string and
measure the longest run.

**Cost.** Time `O(n·m)`, space `O(n)`.

```
n = m = 2·10⁵  ⇒  n·m = 4·10¹⁰ character steps
Java does ~10⁸ simple ops/s  ⇒  ~400 s  ⇒  TLE (limit 1.00 s)
```

**The fix everyone reaches for, and why it breaks.** "Keep a
`PriorityQueue` of run lengths." Insertion is fine; the problem is
that a flip *removes* up to three run lengths from the multiset, and a
binary heap cannot delete an arbitrary element. Lazy deletion needs a
way to recognise a stale entry, which means giving every run an
identity and a version — doable, but you are now maintaining a
hand-rolled indexed heap under pressure.

**Read it as:** the real difficulty is not "find the longest run", it
is **maximum over a multiset that shrinks**. Every workable solution
is some answer to that, and `PriorityQueue` is not one.

**The patch-locally idea also fails.** "Only runs near `x` change, so
adjust `best` by hand." Adjusting upward is fine. Adjusting *downward*
is not: after splitting the unique longest run you have no idea what
the second-longest run was, and finding out costs a full scan.

---

## 4. Optimal approach

Store, for every segment tree node, five numbers about its slice:

```
  len   how many bits the slice covers
  pre   longest run starting at the slice's LEFT edge
  suf   longest run ending at the slice's RIGHT edge
  best  longest run anywhere inside the slice
  lc/rc the bit at the left edge and at the right edge
```

The merge is the whole algorithm. Two children, glued:

```
    left child            right child
  ┌─────────────────┐   ┌───────────────┐
  │  0  0  1  1  1  │   │  1  1  0  0   │
  └─────────────────┘   └───────────────┘
   len 5  pre 2  suf 3   len 4  pre 2  suf 2
   best 3  lc 0  rc 1    best 2  lc 1  rc 0

   rc(left) = 1 = lc(right)   ⇒  the runs touch
   crossing run = suf(left) + pre(right) = 3 + 2 = 5   ◀
   best(parent) = max( 3 , 2 , 5 ) = 5

   pre(parent) = 2   (left's pre stops before the edge)
   suf(parent) = 2   (right's suf stops before the edge)
```

**Read it as:** the only run a child cannot see is the one that
straddles the split, and that run is exactly `suf(left) + pre(right)`
when the touching bits agree.

- `pre` grows past a child only when that child is **entirely** one
  bit, i.e. `pre == len`; then `pre(parent) = len(left) + pre(right)`
- `suf` is the mirror image: `suf == len` on the right child lets it
  reach back into the left one
- with `9` bits `0 0 1 1 1 1 1 0 0`, the answer is the five `1`s, and
  neither child alone contains them

**The algorithm in four steps.**

1. Build the tree over the initial string, one leaf per bit. A leaf
   has `len = pre = suf = best = 1` and `lc = rc =` its bit.
2. For each query, invert the stored bit at `x`.
3. Walk down to leaf `x`, rewrite it, and re-merge on the way back up.
   That is `⌈log₂ n⌉ ≈ 18` merges.
4. Print `best` at the root.

**Invariant.** Every node's five numbers describe exactly the current
contents of its slice, so the root's `best` is the answer at all
times — no separate bookkeeping and nothing to invalidate.

**Why this beats the multiset version in Java.** Six `int`/`byte`
arrays and pure index arithmetic: no `Integer` boxing, no `TreeMap`
node allocation, no comparator dispatch. Trap 6 in
00-Java-Toolkit.md is exactly this choice, and here it is the
difference between ~200 ms and a nervous submission.

---

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;

public class Main {

    static int n;
    static int[] len, pre, suf, best;
    static byte[] lc, rc, s;

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        String str = io.next();          // line 1 IS the string
        n = str.length();                // n is never given
        s = new byte[n + 1];
        for (int i = 1; i <= n; i++)
            s[i] = (byte) (str.charAt(i - 1) - '0');

        int sz = 4 * n;
        len = new int[sz]; pre = new int[sz];
        suf = new int[sz]; best = new int[sz];
        lc = new byte[sz]; rc = new byte[sz];
        build(1, 1, n);

        int m = io.nextInt();
        StringBuilder sb = new StringBuilder();
        for (int q = 0; q < m; q++) {
            int x = io.nextInt();
            s[x] ^= 1;                   // flip first, leaf reads s
            update(1, 1, n, x);
            sb.append(best[1]).append(q + 1 == m ? '\n' : ' ');
        }
        System.out.print(sb);
    }

    static void leaf(int v, int i) {
        len[v] = pre[v] = suf[v] = best[v] = 1;
        lc[v] = rc[v] = s[i];
    }

    static void pull(int v) {
        int a = v << 1, b = a | 1;
        len[v] = len[a] + len[b];
        lc[v] = lc[a]; rc[v] = rc[b];
        boolean join = rc[a] == lc[b];
        pre[v] = (join && pre[a] == len[a])
                 ? len[a] + pre[b] : pre[a];
        suf[v] = (join && suf[b] == len[b])
                 ? len[b] + suf[a] : suf[b];
        int t = Math.max(best[a], best[b]);
        if (join) t = Math.max(t, suf[a] + pre[b]);
        best[v] = t;
    }

    static void build(int v, int l, int r) {
        if (l == r) { leaf(v, l); return; }
        int mid = (l + r) >>> 1;
        build(v << 1, l, mid);
        build(v << 1 | 1, mid + 1, r);
        pull(v);
    }

    static void update(int v, int l, int r, int i) {
        if (l == r) { leaf(v, l); return; }
        int mid = (l + r) >>> 1;
        if (i <= mid) update(v << 1, l, mid, i);
        else update(v << 1 | 1, mid + 1, r, i);
        pull(v);
    }

    // ------ harness from 00-Java-Toolkit.md §3 ------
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
            int x = 0;
            while (c >= '0') { x = x * 10 + c - '0'; c = read(); }
            return x;
        }

        String next() throws IOException {
            int c = read();
            while (c <= ' ') c = read();
            StringBuilder t = new StringBuilder();
            while (c > ' ') { t.append((char) c); c = read(); }
            return t.toString();
        }
    }
}
```

Recursion depth is `⌈log₂ 2·10⁵⌉ = 18`, so the default JVM stack is
never in danger — trap 5 does not apply here.

---

## 6. Complexity

| Approach | Time | Space | Verdict at max n |
|---|---|---|---|
| Rescan per flip | `O(n·m)` | `O(n)` | ~400 s, TLE |
| Heap of run lengths | — | `O(n)` | wrong: no delete |
| Boundaries + TreeMap | `O((n+m) log n)` | `O(n)` | AC, boxed, ~2× |
| Segment tree | `O(n + m log n)` | `O(n)` | ~200 ms, AC |

The third row is the genuinely elegant alternative: keep a `TreeSet`
of run boundaries plus a `TreeMap<Integer,Integer>` counting run
lengths. A flip touches at most two boundaries, each touch replaces
two gap lengths with one or one with two, and the answer is
`lastKey()`. Correct, shorter, and slower in Java for the boxing
reason above.

---

## 7. Gotchas

- **`n` is not in the input.** Line 1 *is* the string; `n` is its
  length. Reading an integer first consumes the bit string as a number
  and the program silently does nothing sensible.
- **Flip the stored bit before descending.** `leaf()` reads `s[i]`,
  so `s[x] ^= 1` must come first. Reversed, the tree lags one query
  behind and the first answer already looks plausible.
- **Positions are 1-based.** The tree here is built over `1 … n` to
  match, which is why `s` has length `n + 1`.
- **Size the node arrays `4n`, not `2n`.** A non-power-of-two `n`
  overshoots `2n` on the recursive layout; `4n` is the safe bound.
  With `n = 2·10⁵` that is six arrays of `8·10⁵` entries, ~13 MB.
- **`pre` only grows through a *fully uniform* child.** Dropping the
  `pre[a] == len[a]` test makes `pre` claim runs that do not reach the
  edge, and the crossing term then double-counts. Test `01` then flip
  bit `2`: expect `2`.
- **One line of output, one `StringBuilder`.** `2·10⁵` `println`
  calls is trap 2 and costs more than the whole segment tree.
- **The answer is never `0`.** Any non-empty string has a run of at
  least `1`; with `n = 1` every answer is `1`.

---

## 8. Interview angle

- The interviewer wants to hear you name the real obstacle: "the
  maximum has to survive deletions." Candidates who jump to a heap get
  walked into the deletion problem; candidates who say it first get to
  choose the structure.
- **Expected follow-up:** "what exactly does each node store, and why
  those fields?" The answer is the derivation in §4 — a node must
  carry whatever the parent needs, and the parent needs the runs that
  touch the split, hence `pre`, `suf` and the two edge bits.
- **Second follow-up:** "now the alphabet is not binary." Nothing
  changes. `lc`/`rc` already hold a symbol and `join` is already an
  equality test — which is precisely LeetCode 2213, where the updates
  assign letters instead of flipping bits.
- **Transfers to:** LeetCode 2213, 715 (Range Module), 699 (Falling
  Squares) — the family where the segment tree node is a small
  algebraic object with an associative merge, not a number.
