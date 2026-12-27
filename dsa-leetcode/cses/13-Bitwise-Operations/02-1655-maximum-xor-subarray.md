# 02. Maximum Xor Subarray

> **CSES 1655** · [Task page](https://cses.fi/problemset/task/1655)
> **Difficulty** ★★★★☆ · **Pattern** xor prefix + binary trie
> **LeetCode cousin** Maximum XOR of Two Numbers in an Array (LC 421)
> **Harness** FastIO required

## 1. The problem

Given an array of `n` integers, find the largest value obtainable as the
xor of a contiguous, non-empty subarray.

**Input.** Line 1: `n`. Line 2: `x₁ x₂ … xₙ`.

**Output.** One integer — the maximum xor sum of a subarray.

| Field | Value | Note |
|---|---|---|
| `n` | `1 ≤ n ≤ 2·10⁵` | 2·10⁵ tokens ⇒ FastIO |
| `xᵢ` | `0 ≤ xᵢ ≤ 10⁹` | `10⁹ < 2³⁰`, so 30 bit columns |
| Time limit | 1.00 s | |
| Memory limit | 512 MB | the trie is the tight resource |

**Example**

```
Input
4
5 1 5 9

Output
13
```

The subarray `[1, 5, 9]` xors to `1 ⊕ 5 ⊕ 9 = 13`, and nothing beats it.

## 2. What is really being asked

**Xor is its own inverse, so a subarray is a difference of prefixes.**
Define `p₀ = 0` and `pᵢ = x₁ ⊕ … ⊕ xᵢ`. Shared terms cancel, so the xor
of `x[l..r]` is exactly `pᵣ ⊕ p₍ₗ₋₁₎`. The subarray story disappears:
we pick **two distinct prefix values** and xor them — LC 421 verbatim,
on the `n + 1` prefixes.

**Maximum xor pair is a greedy from the top bit down.** Because
`2ᵇ > 2ᵇ⁻¹ + … + 1`, if any stored value differs from the query at bit
`b`, taking it is unconditionally right — no set of lower bits repays
the loss. That is not a heuristic, it is forced by place value.

**The structure answering "does a value differing here exist" is a
binary trie:** a prefix tree keyed on bits, MSB first. Descending it
*is* the greedy, one array lookup per level.

## 3. Brute force

*"Fix `l`, sweep `r` to the right carrying a running xor, keep the
max."* Two nested loops, one accumulator, no cleverness — the thing you
should say out loud before you say "trie".

**Cost.** Time `O(n²)`, space `O(1)`.

```
n = 2·10⁵  ⇒  n²/2 = 2·10¹⁰ iterations
Java does ~10⁸ simple ops/s  ⇒  ~200 s   (limit 1.00 s)
```

The prefix-xor rewrite alone does **not** help — comparing all pairs
`pᵢ ⊕ pⱼ` is still `O(n²)`. It buys nothing until it is paired with a
structure that finds the best partner in `O(30)`, not `O(n)`.

## 4. Optimal approach

**Step one — collapse to prefixes.**

```
 array  :     5      1      5      9
 prefix : p0=0  p1=5  p2=4  p3=1  p4=8

 xor of x[l..r]  =  p[r] ⊕ p[l-1]

 x[2..4] = 1 ⊕ 5 ⊕ 9 = 13   and   p4 ⊕ p1 = 8 ⊕ 5 = 13  ✓
```

**Read it as:** the terms `x₁ … x₍ₗ₋₁₎` appear in both prefixes, and any
value xored with itself is `0`, so they cancel and only the window
survives.

- `p[r]` — xor of the first `r` elements, with `p[0] = 0` by convention
- `⊕` — bitwise xor

**Step two — file the prefixes into a trie, MSB first.** Write the five
prefix values as bit columns (four bits shown; the code uses 30):

```
        b3 b2 b1 b0
  p0=0   0  0  0  0
  p1=5   0  1  0  1
  p2=4   0  1  0  0
  p3=1   0  0  0  1
  p4=8   1  0  0  0
```

Each row is a root-to-leaf path. Share the common heads:

```
  (root)
    ├── 0 ──┬── 0 ── 0 ──┬── 0   p0 = 0000
    │       │            └── 1   p3 = 0001
    │       └── 1 ── 0 ──┬── 0   p2 = 0100
    │                    └── 1   p1 = 0101
    └── 1 ──── 0 ── 0 ────── 0   p4 = 1000
       b3      b2   b1       b0
```

**Step three — query by taking the opposite branch whenever it exists.**
To maximise `p4 ⊕ u` over everything already stored, at each level
prefer the child labelled `1 − bit(p4)`:

```
 bit | p4 | want | branch exists? | best so far
 ----+----+------+----------------+-------------
  b3 |  1 |   0  |  yes  ──► take | 1000 =  8
  b2 |  0 |   1  |  yes  ──► take | 1100 = 12
  b1 |  0 |   1  |  no   ──► fall | 1100 = 12
  b0 |  0 |   1  |  yes  ──► take | 1101 = 13
```

**Read it as:** at every level spend the opposite branch if it is in
stock, otherwise follow the matching branch and forfeit that bit.

- "want" — the child that would make the xor `1` at this position
- "fall" — that child is absent, so descend the matching one and leave
  this bit of the answer at `0`

**The steps.**

1. Insert `p₀ = 0` into an empty trie.
2. Sweep `i = 1 … n`, keeping `p` as the running prefix xor.
3. For each `p`, **query first** — against everything inserted so far —
   then insert `p`. A query is 30 levels of the descent traced above.
4. Keep the running maximum of the query results; print it.

**Why query-then-insert is the correctness argument.** It forces the
partner to be some `pⱼ` with `j < i`, so `x[j+1..i]` is non-empty.
Insert first and `pᵢ ⊕ pᵢ = 0` becomes legal — harmless for a maximum,
fatal for the "minimum xor subarray" variant.

**Invariant.** Before index `i` is processed the trie holds exactly
`{p₀, …, p₍ᵢ₋₁₎}`, and `best` is the maximum `pₐ ⊕ p_b` over `a<b<i`.

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;

public class Main {

    static final int B = 30;        // 10^9 < 2^30, so bits 29..0
    static int[] nxt;               // children: 2*node, 2*node+1
    static int nodes = 1;           // node 1 is the root, 0 = absent

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt();

        // every insert adds at most B nodes, plus the root
        nxt = new int[2 * (B * (n + 1) + 2)];

        int p = 0, best = 0;
        insert(p);                  // p0 = 0 must be available
        for (int i = 0; i < n; i++) {
            p ^= io.nextInt();
            int q = query(p);       // query BEFORE insert: j < i
            if (q > best) best = q;
            insert(p);
        }

        io.println(best);
        io.flush();
    }

    static void insert(int v) {
        int cur = 1;
        for (int b = B - 1; b >= 0; b--) {
            int d = (v >>> b) & 1;
            int at = 2 * cur + d;
            if (nxt[at] == 0) nxt[at] = ++nodes;
            cur = nxt[at];
        }
    }

    // max of v ^ u over all u already inserted
    static int query(int v) {
        int cur = 1, res = 0;
        for (int b = B - 1; b >= 0; b--) {
            int d = (v >>> b) & 1;
            int want = 2 * cur + (d ^ 1);
            if (nxt[want] != 0) {
                res |= 1 << b;
                cur = nxt[want];
            } else {
                cur = nxt[2 * cur + d];
            }
        }
        return res;
    }

    // ---------- reusable harness (00-Java-Toolkit.md) ----------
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

## 6. Complexity

| Approach | Time | Space | Verdict at `n = 2·10⁵` |
|---|---|---|---|
| All subarrays, or all prefix pairs | `O(n²)` | `O(1)` | `~200 s` — TLE |
| Prefix + binary trie | `O(n·B)` | `O(n·B)` | `6·10⁶` steps, ~60 ms |

Memory is `2·30·(n+1)` ints ≈ **48 MB** — inside 512 MB, but it is the
resource to sanity-check before committing to a trie.

## 7. Gotchas

- **Query before insert.** Inserting `pᵢ` first lets it pair with
  itself, silently legalising the empty subarray. It cannot change a
  maximum, but the identical code shape with `min` returns `0` always.
- **`p₀ = 0` must be inserted.** Forget it and every subarray starting
  at index 1 is invisible: on `x = [9]` the answer drops from `9` to `0`.
- **Size the trie for `n + 1` inserts, not `n`**, and make the root node
  `1`: `0` already means "absent", so a root at `0` makes
  `nxt[at] == 0` ambiguous and the descent silently loops to the root.
- **Never write `new int[maxNodes][2]`.** Six million tiny `int[2]`
  objects cost header overhead and wreck cache locality. One flat array
  with `2*node + d` indexing is the version that passes.

## 8. Interview angle

- **What is probed:** the prefix-xor rewrite. They want "xor is its own
  inverse, so subarray becomes pair-of-prefixes" inside the first
  minute; the trie is the standard second half.
- **The follow-up they ask next** is the counting version: *"how many
  subarrays xor to exactly `k`?"* That drops the trie entirely for a
  frequency map on `p[r] ⊕ k` — LC 1442 / LC 560 territory. Saying "the
  trie is overkill here" scores more than writing one.
- **Transfers to:** LC 421, LC 1707 *Maximum XOR With an Element From
  Array* (offline sort + trie), and the persistent-trie family. It is
  also the deliberate contrast to `03-3191-maximum-xor-subset.md`: pairs
  want a trie, arbitrary subsets want a linear basis.
