# 15. Permutation Order

> **CSES 3397** · [Task page](https://cses.fi/problemset/task/3397)
> **Difficulty** ★★★☆☆ · **Pattern** Factorial number system (Lehmer)
> **LeetCode cousin** Permutation Sequence — LC 60
> **Harness** FastIO required

## 1. The problem

Write `p(n, k)` for the `k`-th permutation of `1…n` in lexicographic
order, so `p(4,1) = [1,2,3,4]` and `p(4,2) = [1,2,4,3]`. Answer `t`
queries of two kinds, in both directions:

- `1 n k` — print `p(n, k)`, the permutation.
- `2 n p₁ … pₙ` — print `k`, the rank of that permutation.

**Input.** First line `t`; then one query per line, in either form.
**Output.** One answer per query: a permutation, or a single integer.

| Quantity | Bound |
|---|---|
| `t` | up to `1000` |
| `n` | `1 ≤ n ≤ 20` |
| `k` | `1 ≤ k ≤ n!` (`20! ≈ 2.43·10¹⁸`) |
| Time limit | 1.00 s |
| Memory limit | 512 MB |

**Example.**

```
Input:
6
1 4 1
1 4 2
2 4 1 2 3 4
2 4 1 2 4 3
1 5 42
2 5 2 4 5 3 1

Output:
1 2 3 4
1 2 4 3
1
2
2 4 5 3 1
42
```

Queries 3 and 4 invert queries 1 and 2, and queries 5 and 6 invert
each other — the sample is deliberately a round trip.

## 2. What is really being asked

**This is a number base, not a search.** Lex order on permutations
has rigid block structure: every permutation starting with `1`
precedes every one starting with `2`, and there are exactly `(n−1)!`
of each. The first element is decided by which `(n−1)!`-sized block
`k` lands in — a division, not a scan.

**Recursing gives a positional number system** whose place values are
`(n−1)!, (n−2)!, …, 1!, 0!` instead of powers of ten: the **factorial
number system**, whose digit string is the **Lehmer code**.

**Both query types are one machine run in reverse.** Unranking divides
`k` by the place values to get digits; ranking multiplies digits by
place values to rebuild `k`.

## 3. Brute force

**The honest first idea.** Start from `[1,2,…,n]` and call
`nextPermutation` `k−1` times; for type 2, step forward counting until
you hit the given permutation.

**Cost.** Time `O(k · n)` per query, space `O(n)`.

```
n = 20, k = 20! ≈ 2.43·10¹⁸ steps for ONE query
Java does ~10⁸ simple ops/s  ⇒  ~7.7·10¹⁰ s  ≈  2400 years
```

**The half-clever repair also fails.** Precomputing all `n!`
permutations into an array would be `O(1)` per query — if you could
store `2.43·10¹⁸` of them. You cannot store `10⁹`.

**The tell is in the constraints.** `n ≤ 20` is not "small enough to
brute force". It is the largest `n` whose factorial still fits a
`long` (`2.43·10¹⁸` against `9.22·10¹⁸`) — a hint that `k` is meant to
be *arithmetic*, not a loop counter.

## 4. Optimal approach

**Step 1 — the block structure.** In lex order the first `(n−1)!`
permutations start with the smallest available value, the next
`(n−1)!` with the second smallest, and so on. Working 0-indexed
(`k' = k − 1`):

```
digit  = k' / (n−1)!      which block → which available value
k'     = k' % (n−1)!      position inside that block
```

then recurse on the remaining `n−1` values.

- `digit` — an **index into the sorted list of unused values**, not
  the value itself. This is the single most common bug here.
- digit `i` always satisfies `0 ≤ digit < n − i`

**Worked numeric example — `p(5, 42)`, the sample's fifth query.**
`k' = 41`. Place values `4! 3! 2! 1! 0!` = `24 6 2 1 1`:

```
┌──────┬──────┬───────────────┬───────┬──────────────────┐
│ slot │ base │ 41 → divide   │ digit │ available list   │
├──────┼──────┼───────────────┼───────┼──────────────────┤
│  1st │  24  │ 41 = 1·24 +17 │   1   │ [1,2,3,4,5] → 2  │
│  2nd │   6  │ 17 = 2·6  + 5 │   2   │ [1,3,4,5]   → 4  │
│  3rd │   2  │  5 = 2·2  + 1 │   2   │ [1,3,5]     → 5  │
│  4th │   1  │  1 = 1·1  + 0 │   1   │ [1,3]       → 3  │
│  5th │   1  │  0 = 0·1  + 0 │   0   │ [1]         → 1  │
└──────┴──────┴───────────────┴───────┴──────────────────┘
        Lehmer code [1,2,2,1,0]  →  2 4 5 3 1
```

Exactly the sample's answer. Read the "available list" column as: take
the element at index `digit`, then delete it.

**Step 2 — ranking is the same table read backwards.** Given the
permutation, digit `i` is *how many unused values are smaller than*
`pᵢ`. Rebuild `k`:

```
k = 1 + Σ  digitᵢ · (n − 1 − i)!
        i
```

Check on `2 4 5 3 1`: at slot 1 the unused set is `{1,2,3,4,5}` and
one value (`1`) is below `2`, so `digit₁ = 1`; at slot 2 the unused
set is `{1,3,4,5}` and two (`1,3`) are below `4`, so `digit₂ = 2`.
That rebuilds `[1,2,2,1,0]` and
`1·24 + 2·6 + 2·2 + 1·1 + 0 + 1 = 42` ✓.

**Step 3 — why the `+1`.** Ranks are 1-based in the statement and
0-based in the arithmetic. Subtract one on the way in, add one on the
way out, and never mix conventions inside the loop.

**Invariant.** Before each slot the remaining values are held sorted,
and `k'` is strictly below the factorial of the count left — so
`digit` is always a legal index.

**Cost.** Deleting from a sorted array is `O(n)`, so `O(n²) = 400` per
query. A Fenwick tree would give `O(n log n)` and is pure ceremony at
`n = 20`.

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;

public class Main {

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        long[] f = new long[21];
        f[0] = 1;
        for (int i = 1; i <= 20; i++) f[i] = f[i - 1] * i;

        int t = io.nextInt();
        while (t-- > 0) {
            int type = io.nextInt();
            int n = io.nextInt();
            if (type == 1) unrank(io, f, n);
            else rank(io, f, n);
        }
        io.flush();
    }

    // k -> permutation
    static void unrank(FastIO io, long[] f, int n)
            throws IOException {
        long k = io.nextLong() - 1;      // to 0-based
        int[] avail = new int[n];
        for (int i = 0; i < n; i++) avail[i] = i + 1;
        int m = n;                       // live length of avail
        for (int i = 0; i < n; i++) {
            long blk = f[n - 1 - i];
            int d = (int) (k / blk);     // index, not value
            k %= blk;
            if (i > 0) io.print(" ");
            io.print(avail[d]);
            System.arraycopy(avail, d + 1, avail, d, m - d - 1);
            m--;
        }
        io.println();
    }

    // permutation -> k
    static void rank(FastIO io, long[] f, int n)
            throws IOException {
        int[] p = new int[n];
        for (int i = 0; i < n; i++) p[i] = io.nextInt();
        boolean[] used = new boolean[n + 2];
        long k = 0;
        for (int i = 0; i < n; i++) {
            int smaller = 0;
            for (int v = 1; v < p[i]; v++) {
                if (!used[v]) smaller++;
            }
            k += smaller * f[n - 1 - i];   // int * long
            used[p[i]] = true;
        }
        io.println(k + 1);                 // back to 1-based
    }

    // ---------- reusable harness ----------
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
            return (int) nextLong();
        }

        long nextLong() throws IOException {
            int c = read();
            while (c <= ' ') c = read();
            boolean neg = c == '-';
            if (neg) c = read();
            long x = 0;
            while (c >= '0') { x = x * 10 + c - '0'; c = read(); }
            return neg ? -x : x;
        }

        void print(Object o)   { sb.append(o); }
        void println(Object o) { sb.append(o).append('\n'); }
        void println()         { sb.append('\n'); }

        void flush() {
            System.out.print(sb);
            System.out.flush();
        }
    }
}
```

## 6. Complexity

| Approach | Time per query | Space | Verdict at n = 20 |
|---|---|---|---|
| Step with nextPermutation | `O(k · n)` | `O(n)` | 2.4·10¹⁸ steps |
| Precompute all of `n!` | `O(1)` | `O(n! · n)` | cannot be stored |
| Factorial number system | `O(n²)` | `O(n)` | 400 ops, instant |

Total work across `t = 1000` queries is about `4·10⁵` operations. The
runtime is dominated by reading the input.

## 7. Gotchas

- **`StreamTokenizer` silently destroys `k`.** It parses numbers into
  a `double`, and `20! = 2.43·10¹⁸` is far past `2⁵³ ≈ 9·10¹⁵` where
  `double` stops being exact. Use the byte-level `nextLong` from
  `00-Java-Toolkit.md` §3, or `Long.parseLong`.
- **`20!` fits a `long`, `21!` does not** (`2.43·10¹⁸` against a
  ceiling of `9.22·10¹⁸`). The bound `n ≤ 20` is chosen for exactly
  this; never size the factorial table past `20`.
- **The digit is an index, not a value.** `d = k / blk` is a position
  in the *remaining* sorted list. Printing `d + 1` is right for the
  first slot and then quietly diverges.
- **Off-by-one on `k`.** Subtract `1` right after reading, add `1`
  just before printing. Anywhere else and `p(n,1)` returns the second
  permutation.
- **`n = 1` must work.** One slot, `f[0] = 1`, digit `0`, output `1`;
  ranking `[1]` gives `0 + 1 = 1`. Check it rather than assume it.

## 8. Interview angle

- **What is probed:** can you see lex order as a mixed-radix number?
  The moment you say "each first element owns a block of `(n−1)!`, so
  this is a division", the problem is over.
- **The follow-up:** "drop the `O(n)` deletion." Keep a Fenwick tree
  of which values remain and binary-search for the `d`-th survivor →
  `O(n log n)`. Pointless at `n = 20`, essential at `n = 10⁵`.
- **The second follow-up:** "rank a permutation with repeated
  elements." Place values stop being factorials and become
  multinomials of the remaining multiset — the same machine built on
  `12-1715`'s formula.
- **Transfers to:** LC 60 (Permutation Sequence) is the unrank half
  verbatim; LC 31 (Next Permutation) is the `+1` step of this number
  system.
