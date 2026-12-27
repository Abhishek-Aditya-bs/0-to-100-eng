# 04. Permutation Prime Sums

> **CSES 3423** · [Task page](https://cses.fi/problemset/task/3423)
> **Difficulty** ★★★★☆ · **Pattern** Bertrand blocks, mirror a prefix
> **LeetCode cousin** none — pure CP (the sieve itself is LC 204)
> **Harness** BufferedReader is fine — FastIO inlined for uniformity

## 1. The problem

Given `n`, print two permutations `a` and `b` of `1 … n` such that
`a_i + b_i` is prime in every column. Print `IMPOSSIBLE` if that is not
achievable.

**Input.** One line: `n`.

**Output.** Two lines: `a`, then `b`. Any valid pair scores.

| Quantity | Range |
|---|---|
| `n` | `1 ≤ n ≤ 10⁵` |
| largest sum possible | `2n − 1 < 2·10⁵` → sieve to `2n` |

Time limit 1.00 s, memory 512 MB.

**Example**

```
Input:
5

Output:
2 1 3 5 4
5 1 4 2 3
```

The column sums are `7, 2, 7, 7, 7` — all prime. The solution below
prints `1 2 3 4 5` over `1 5 4 3 2`, with sums `2, 7, 7, 7, 7`.

## 2. What is really being asked

**Parity does almost all of the work.** A prime is odd, with exactly
one exception. So for every column:

```
a_i + b_i even  ⇒  it must BE 2  ⇒  a_i = b_i = 1
a_i + b_i odd   ⇒  one of a_i, b_i is odd, the other even
```

**Read it as:** every column either pairs an odd with an even, or is
the unique column `1 + 1 = 2`.

**Now count, and the structure is forced.** Let `s` be the number of
columns with both entries odd and `t` the number with both even. Both
rows contain `⌈n/2⌉` odd values, which pins everything:

```
odd in a:  s + u = ⌈n/2⌉        u = #(a odd, b even)
odd in b:  s + w = ⌈n/2⌉        w = #(a even, b odd)
⇒ u = w,  and  s − t = ⌈n/2⌉ − ⌊n/2⌋ = n mod 2
```

**Read it as:** the odd-odd columns outnumber the even-even columns by
exactly the parity imbalance of `1 … n`.

- `⌈x⌉`, `⌊x⌋` — round up, round down
- `u`, `w` — the two mixed-parity column types

A same-parity column forces `a_i = b_i = 1`, and each row owns exactly
one `1`, so `s + t ≤ 1`. Combined:

```
n even  ⇒  s = t = 0        every column is odd + even
n odd   ⇒  s = 1, t = 0     exactly one column is 1 + 1
```

**That is the shape of every solution that could ever exist**, and it
is why the construction below pairs *contiguous blocks of even length*
and finishes off an odd leftover with the column `1 + 1`. **This task
is never `IMPOSSIBLE`** — §4 builds an answer for every `n` — but you
only see *why* the construction has to look like that from this count.

## 3. Brute force

**The honest first idea.** Bipartite matching: left vertex `i`, right
vertex `j`, an edge when `i + j` is prime; a perfect matching is the
answer. Existence is then Hall's condition, and Hopcroft–Karp finds it.

**Cost.** Time `O(E√V)`, space `O(E)`.

```
edges ≈ n² / ln(2n) = 10¹⁰ / 12 ≈ 8 × 10⁸  ⇒  3 GB of adjacency
Java does ~10⁸ simple ops/s  ⇒  MLE, then TLE
```

**The cheap-looking greedy also dies.** Sweep `i = 1 … n` and grab any
unused `j` with `i + j` prime. Nothing stops the last few values from
being mutually incompatible, and each restart costs another full sweep.
Both approaches ignore the one fact that makes this easy: **you get to
choose the prime first and let the values follow.**

## 4. Optimal approach

**Bertrand's postulate.** For every `m ≥ 1` there is a prime `p` with
`m < p ≤ 2m`. (Chebyshev proved it in 1852; on the judge you just use
it.) That single fact turns the problem into a two-line loop.

**The block.** Take the smallest prime `p > m`. Pair every value in the
window `[p − m, m]` with its mirror `p − i`:

```
i      :  p−m   p−m+1   …   m−1    m
p − i  :   m     m−1    …  p−m+1  p−m
sum    :   p      p     …    p     p
```

**Read it as:** a contiguous window folded onto itself, every column
summing to the same prime.

- `p − m ≥ 1` because `p > m`; the window is non-empty because `p ≤ 2m`
- `p` is odd (for `m ≥ 2`), so the window has even length — exactly the
  odd/even balance §2 demands

Everything below `p − m` is untouched, so **recurse on the prefix
`1 … p − m − 1`**, which is strictly shorter.

**Worked trace,** `n = 8`:

```
m = 8   smallest prime > 8 is 11  (and 11 ≤ 16 ✓)
        window [11−8, 8] = [3, 8]
        leftover m = 11 − 8 − 1 = 2

m = 2   smallest prime > 2 is 3   (3 ≤ 4 ✓)
        window [1, 2],  leftover m = 3 − 2 − 1 = 0

 a :  1  2 | 3   4   5   6   7   8
 b :  2  1 | 8   7   6   5   4   3
 + :  3  3 | 11  11  11  11  11  11     all prime ✓
```

**Why it terminates fast.** The next `m` is `p − m − 1`, i.e. the prime
*gap* above `m` minus one — not half of `m`. Below `2·10⁵` the largest
gap between consecutive primes is 86, so after one step `m` is already
tiny. Measured over every `n ≤ 10⁵`: **at most 4 blocks**, worst at
`n = 89`.

**The invariant.** *At the top of each iteration, values `1 … m` are
still completely unassigned and everything above `m` is already paired
inside a finished block* — so the sub-problem is always an untouched
prefix, identical in shape to the original.

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;

public class Main {

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt();

        boolean[] comp = new boolean[2 * n + 2];   // sieve to 2n
        for (int i = 2; (long) i * i <= 2L * n + 1; i++)
            if (!comp[i])
                for (int j = i * i; j <= 2 * n + 1; j += i)
                    comp[j] = true;

        int[] b = new int[n + 1];
        int m = n;
        while (m >= 1) {
            int p = m + 1;             // Bertrand guarantees p <= 2m
            while (comp[p]) p++;       // p >= 2 always, no guard
            for (int i = p - m; i <= m; i++) b[i] = p - i;
            m = p - m - 1;             // strictly smaller prefix
        }

        for (int i = 1; i <= n; i++) { // a is the identity
            io.print(i);
            io.print(i == n ? '\n' : ' ');
        }
        for (int i = 1; i <= n; i++) {
            io.print(b[i]);
            io.print(i == n ? '\n' : ' ');
        }
        io.flush();                    // MANDATORY
    }

    // ---------- harness (00-Java-Toolkit.md, trimmed) ----------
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

        void print(int v)  { sb.append(v); }
        void print(char c) { sb.append(c); }

        void flush() {
            System.out.print(sb);
            System.out.flush();
        }
    }
}
```

**Verified** by a property checker, not a diff: every `n` from 1 to 399
plus `n = 1000, 4096, 9999, 50 000, 99 991, 100 000`. For each, the
checker asserts both lines are permutations of `1…n` and tests every
column sum against an independent sieve. Largest case ran in
**0.11 s**.

## 6. Complexity

| Approach | Time | Space | Verdict at max n |
|---|---|---|---|
| Hopcroft–Karp matching | `O(E√V)` | `O(n²/ln n)` | 3 GB, MLE |
| Greedy with restarts | `O(n²)` worst | `O(n)` | `10¹⁰` ops, TLE |
| Bertrand blocks | `O(n log log n)` | `O(n)` | 0.11 s at `10⁵` |

The `log log n` is the sieve; the construction itself is one pass, and
the number of blocks is `≤ 4` for every `n` in range.

## 7. Gotchas

- **Sieve to `2n`, not `n`.** The first prime is above `n` by
  construction, so a `boolean[n + 1]` throws
  `ArrayIndexOutOfBoundsException` on the very first block.
- **Both ends of `m < p ≤ 2m` matter.** `p > m` keeps the window inside
  `[1, m]`; `p ≤ 2m` keeps it non-empty and the leftover `p − m − 1`
  strictly below `m`. Any prime in that range is correct — the smallest
  is simply the one that keeps the block count at four.
- **`n = 1` is legal** and answers `1` over `1`: the sum is `2`, the
  one even prime, which is exactly the `s = 1` column §2 predicted for
  odd `n`. Special-casing it as impossible is the classic wrong answer.
- **Two separate output lines.** Interleaving `a_i` and `b_i` on one
  line, or printing the pairs, is a wrong answer even though the data
  is right.
- **Never `IMPOSSIBLE`.** Bertrand's postulate is total: it holds for
  every `m ≥ 1`, so the loop always finds its prime and always
  terminates with `m = 0`.
- **The scan `while (comp[p]) p++` is not a bottleneck** — its length
  is a prime gap (`≤ 86` under `2·10⁵`), not `O(m)`.

## 8. Interview angle

- **The probe is whether you argue before you code.** Lead with the
  parity count from §2 — it proves the answer's shape and immediately
  explains why blocks of even length plus an optional `1 + 1` column
  are the only thing that can work.
- **The follow-up is "why does your loop terminate?"** The expected
  answer is Bertrand's postulate. Knowing it is a `m < p ≤ 2m`
  statement — and that the real gap is far smaller — is the difference
  between quoting a theorem and using one.
- **The second follow-up is the matching view:** the same question as
  "does a perfect matching exist in the prime-sum graph?" You just
  proved existence constructively, which is stronger than Hall.
- **Transfers to:** LC 204 Count Primes (the sieve) and every problem
  whose answer is "pick the modulus/prime first, then fit the data to
  it" rather than searching over the data.
