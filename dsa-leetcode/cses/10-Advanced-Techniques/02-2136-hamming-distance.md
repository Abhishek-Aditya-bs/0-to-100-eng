# 02. Hamming Distance

> **CSES 2136** · [Task page](https://cses.fi/problemset/task/2136)
> **Difficulty** ★★★☆☆ · **Pattern** Pack bits, XOR, popcount
> **LeetCode cousin** Total Hamming Distance (LC 477) — same packing,
> different aggregate; also Maximum Product of Word Lengths (LC 318)
> **Harness** FastIO required

---

## 1. The problem

You are given `n` bit strings, all of the same length `k`. The Hamming
distance between two strings is the number of positions where they
differ. Find the **minimum** Hamming distance over all `n(n−1)/2`
pairs.

**Input.** First line: `n` and `k`. Then `n` lines, each a bit string
of length `k`.

**Output.** One integer — the smallest Hamming distance between any
two of the strings.

**Constraints.**

| Quantity | Bound |
|---|---|
| `n` | `2 ≤ n ≤ 2·10⁴` |
| `k` | `1 ≤ k ≤ 30` |
| Time limit | 1.00 s |
| Memory limit | 512 MB |

**Example.**

```
Input
5 6
110111
001000
100001
101000
101110

Output
1
```

`001000` and `101000` differ only in the first position, so their
distance is 1. No pair can do better than 1 here because no two of the
five strings are equal.

---

## 2. What is really being asked

**`k ≤ 30` is a gift wrapped in a story.** Thirty bits fit in a Java
`int` with two bits to spare. Once each string is one `int`, the
distance between two strings is

```
distance(a, b) = popcount(a XOR b)
```

**Read it as:** XOR sets a 1 exactly in the positions where the two
strings disagree, so counting the 1s counts the disagreements.

- `XOR` — `^` in Java, 1 when the bits differ
- `popcount` — the number of set bits, `Integer.bitCount(v)`

**So a pair costs two machine instructions, not `k` comparisons.** The
problem is the difference between an `O(n²k)` triple loop and an
`O(n²)` double loop over ints — a 30× constant that decides AC vs TLE.

**`Integer.bitCount` is not a loop.** HotSpot replaces it with the
x86-64 `POPCNT` instruction, one cycle. This is the single most useful
Java-specific fact for the bitwise section of CSES, and it is why Java
does not need C++'s `__builtin_popcount`.

**The quadratic is intended.** `n ≤ 2·10⁴` gives `2·10⁸` pairs, which
is exactly the ops budget of the toolkit's table for a 1-second limit
with primitive arrays. The author picked `n` so that the bit-packed
version fits and the naive one does not.

---

## 3. Brute force

Keep the strings as `String` (or `char[]`), and for every pair walk
both of them position by position counting mismatches.

**Cost.** Time `O(n² · k)`, space `O(n·k)`.

```
n = 2·10⁴  ⇒  pairs = n(n−1)/2 ≈ 2 × 10⁸
each pair costs k = 30 char compares ⇒ 6 × 10⁹ ops
Java does ~10⁸ simple ops/s ⇒ ~60 s ⇒ TLE (limit 1.00 s)
```

And that is the optimistic count. With `String.charAt` the real figure
includes a bounds check and a field load per character, so the true
factor over the packed version is more like 50×.

**Nothing is wrong with the shape of this algorithm** — the pair loop
survives into the final solution. Only the per-pair cost has to go.

---

## 4. Optimal approach

Read each string straight into an `int` while parsing, then run the
same double loop with a two-instruction body.

```
 "101110"  →  bit-pack while reading  →  a[i] = 0b101110 = 46
 "001000"  →                             a[j] = 0b001000 =  8

        a[i] = 1 0 1 1 1 0
        a[j] = 0 0 1 0 0 0
        XOR  ┌─────────────────┐
             │ 1 0 0 1 1 0     │  ← 1 where they disagree
             └─────────────────┘
        popcount = 3   ⇒  distance 3
```

1. **Parse into ints.** While reading the token, fold each byte in:
   `v = (v << 1) | (c - '0')`. No `String` is ever allocated, which
   matters because `n·k = 6·10⁵` characters arrive.
2. **Double loop.** For `i < j`, compute
   `d = Integer.bitCount(a[i] ^ a[j])` and keep the minimum.
3. **Hoist `a[i]`** into a local `ai` before the inner loop. Inside the
   loop the JIT then does one array load, one XOR, one `POPCNT`, one
   compare — the whole body is register work.
4. **Stop at zero.** The distance is bounded below by 0, so once
   `best == 0` no later pair can improve it. Test it in the *outer*
   loop condition, not the inner one, so you do not pay a branch per
   pair.

**Invariant.** After the outer iteration for index `i` finishes, `best`
is the minimum distance over all pairs `(p, q)` with `p ≤ i`.

**Why `best = k` is the right initial value.** Two strings of length
`k` can disagree in at most `k` positions, and `n ≥ 2` guarantees at
least one real pair, so the initial value is always overwritten by a
genuine distance.

---

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;

public class Main {

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt();
        int k = io.nextInt();
        int[] a = new int[n];
        for (int i = 0; i < n; i++) a[i] = io.nextBits();

        int best = k;               // distance can never exceed k
        for (int i = 0; i < n && best > 0; i++) {
            int ai = a[i];          // hoist: one load per inner pass
            for (int j = i + 1; j < n; j++) {
                int d = Integer.bitCount(ai ^ a[j]);
                if (d < best) best = d;
            }
        }
        io.println(best);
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
            int v = 0;
            while (c >= '0') { v = v * 10 + c - '0'; c = read(); }
            return neg ? -v : v;
        }

        // reads a 0/1 token directly into an int, no String made
        int nextBits() throws IOException {
            int c = read();
            while (c <= ' ') c = read();
            int v = 0;
            while (c > ' ') { v = (v << 1) | (c - '0'); c = read(); }
            return v;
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

| Approach | Time | Space | Verdict at n = 2·10⁴ |
|---|---|---|---|
| `charAt` pair scan | `O(n²k)` | `O(nk)` | `6·10⁹` — TLE |
| Packed XOR + popcount | `O(n²)` | `O(n)` | `2·10⁸` — AC, ~0.4 s |
| Sorted + hashed halves | `O(nk log n)` exp. | `O(n)` | overkill here |

Memory is one `int[2·10⁴]` — 80 kB. The bottleneck is purely the pair
loop, so every constant-factor decision inside it is the whole game.

---

## 7. Gotchas

- **Do not build `String`s.** `n·k = 6·10⁵` characters through
  `next()` and `Integer.parseInt(s, 2)` costs more than the pair loop
  itself and churns the young generation. Parse bytes into the `int`.
- **`k = 30` is deliberate.** 31 bits would still fit an `int`, but 30
  leaves the sign bit clearly unused so `^` and `bitCount` never meet a
  negative value. If a variant pushes `k` to 64, switch to `long` and
  `Long.bitCount` — identical code, same single instruction.
- **Write your own popcount and you lose.** A hand-rolled loop over
  bits, or the SWAR shift-and-mask trick, is 5-20× slower than the
  intrinsic. `Integer.bitCount` is not a convenience wrapper.
- **Zero distance is legal.** Duplicate strings are allowed and the
  answer is then 0, which is exactly what the early exit relies on.
- **Do not parallelise with streams.** `IntStream.range(...).parallel()`
  here loses to the plain loop: the body is too small to amortise the
  fork-join overhead, and CSES gives you one core anyway.

---

## 8. Interview angle

- **The probe is "can you turn a string problem into an integer
  problem".** Saying "`k ≤ 30`, so each row is an `int` and distance is
  `popcount(a ^ b)`" in the first thirty seconds is the whole signal.
- **The follow-up is almost always "now make it sub-quadratic".** The
  standard answer is pigeonhole: to find a pair at distance `≤ d`,
  split the `k` bits into `d+1` blocks; any such pair must agree
  exactly on at least one block, so hash each string by each block and
  only compare inside buckets. That is how real near-duplicate
  detection (SimHash) works.
- **A second follow-up: the *total* Hamming distance over all pairs.**
  That one is `O(nk)`, not quadratic — for each bit position count the
  `c` ones and add `c·(n−c)`. That is LC 477, and the contrast between
  "minimum needs all pairs, total does not" is the point.
- **Transfers to:** LC 318 Maximum Product of Word Lengths (pack a
  26-letter set into an `int`, `a & b == 0` tests disjointness), LC 477
  Total Hamming Distance, LC 1178 Number of Valid Words for Puzzle.
