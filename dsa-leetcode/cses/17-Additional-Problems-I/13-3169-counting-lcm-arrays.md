# 13. Counting LCM Arrays

> **CSES 3169** · [Task page](https://cses.fi/problemset/task/3169)
> **Difficulty** ★★★★★ · **Pattern** Per-prime decoupling + matrix power
> **LeetCode cousin** none — pure CP (1220 Count Vowels Permutation is
> the linear-recurrence half)
> **Harness** BufferedReader is fine — the cost is arithmetic, not I/O

---

## 1. The problem

Given `n` and `k`, count arrays `a_1 … a_n` of **positive integers**
with `lcm(a_i, a_{i+1}) = k` for every `1 ≤ i < n`. Answer each of `t`
test cases modulo `10⁹ + 7`.

**Input** — line 1: `t`. Then `t` lines, each `n k`.

**Output** — `t` integers, one per line.

| Quantity | Bound |
|---|---|
| `t` | `1 ≤ t ≤ 1000` |
| `n` | `2 ≤ n ≤ 10⁹` |
| `k` | `1 ≤ k ≤ 10⁹` |
| Time limit | 1.00 s |
| Memory limit | 512 MB |

**Example**

```
Input          Output
3
3 4            11
4 6            64
1337 42        602746233
```

For `n = 3, k = 4` the 11 arrays are `[1,4,1] [1,4,2] [1,4,4]`
`[2,4,1] [2,4,2] [2,4,4] [4,1,4] [4,2,4] [4,4,1] [4,4,2] [4,4,4]`.
Notice every array is built only from divisors of 4 — that is the
first crack in the problem.

---

## 2. What is really being asked

**Classify it first: this is a number-theory counting problem, not an
array problem.** There is no array to scan — `n` reaches `10⁹`, so `n`
is a *parameter*, not a size. The home sections are
[07 — Mathematics] (factorisation, binary exponentiation) and
[16 — Counting Problems]. Nothing here is ad hoc; two standard tools
are composed, and spotting that composition is the whole task.

**Crack 1: every `a_i` divides `k`.** From `lcm(a_i, a_{i+1}) = k` we
get `a_i | k` immediately — at most 1344 divisors for `k ≤ 10⁹`.

**Crack 2: primes do not talk to each other.** Write each `a_i` as its
exponent vector over the primes of `k`. `lcm` is **componentwise
maximum**, and two vectors are equal iff they agree in every
component. So the constraint splits into one independent constraint
per prime, and the answer is a **product**.

**Crack 3: per prime, the condition is "no two adjacent lows".** For
prime `p` with exponent `e` in `k`, each position is either *full*
(exponent exactly `e`) or *low* (exponent `0 … e-1`). `max = e` means
at least one of every adjacent pair is full — a Fibonacci-shaped chain
count. And `n = 10⁹` says: linear recurrence, matrix power.

---

## 3. Brute force

**The honest first idea.** Enumerate divisors of `k` (call them
`d_1 … d_D`), build the `D × D` compatibility matrix `C` with
`C[u][v] = 1` when `lcm(d_u, d_v) = k`, and count walks of length
`n - 1`: the answer is the sum of all entries of `C^(n-1)`.

That is a correct interview answer and the right *shape* — the final
solution is this idea, shrunk.

**Cost.** Time `O(D³ log n)` per test, space `O(D²)`.

```
k = 735134400 has D = 1344 divisors
D³ = 1344³ ≈ 2.4 × 10⁹  per matrix multiply
log n ≈ 30 multiplies, × 1000 tests
⇒ ~7 × 10¹³ ops   Java does ~10⁸/s   ⇒  centuries  ⇒  TLE
```

**Read it as:** the walk-counting frame is right, the state space is
absurd; `D²` alone (1.8 million `long`s per test) already kills it.

- `D` — number of divisors of `k`
- `C^(n-1)` — matrix power counts length-`(n-1)` walks

**The fix is not a faster matrix.** It is noticing that `C` is a
**tensor product** over the primes of `k`. Factor it and every factor
is a `2 × 2`.

---

## 4. Optimal approach

Fix one prime `p` with `k = p^e · (rest)`. Only the exponent of `p` in
each `a_i` matters for this factor. Label position `i`:

```
   F = exponent is exactly e      →  1 choice
   L = exponent is 0 … e-1        →  e choices

   rule:  max(pos i, pos i+1) = e  ⇔  no two L's adjacent

   position:  1     2     3     4     5
   state:     F     L     F     F     L
              └──ok──┘    └──ok──┘
                    ok          ok

   ILLEGAL:   …  L  L  …      both below e ⇒ max < e
```

**Read it as:** the per-prime count is "weighted binary strings of
length `n` with no two adjacent zeros", where each zero carries weight
`e` and each one carries weight 1.

- `e` — exponent of `p` in `k`
- `F`/`L` — full / low at that position

**The recurrence.** Let `f(m)` be that count for length `m`. Split on
the last position:

```
f(m) = f(m-1) + e · f(m-2)
f(0) = 1        f(1) = e + 1
```

**Read it as:** if the last position is full, the prefix of length
`m-1` is free; if it is low (`e` ways) the position before it must be
full, so the free prefix has length `m-2`.

- `f(1) = e + 1` — one position, any exponent `0 … e`
- `f(2) = 2e + 1` — check: `(e+1)² - e²`, total pairs minus pairs
  where both are low

**Small cases make it inevitable.** For `e = 1` the weights are all 1
and `f` is literally Fibonacci: `f(1)=2, f(2)=3, f(3)=5, f(4)=8` —
that is `Fib(m+2)`. The sample's second case `n = 4, k = 6 = 2·3` is
then `f(4) · f(4) = 8 · 8 = 64`, and the sample says 64. The
recurrence is not guessed; it is confirmed before any code is written.

**Push it to `n = 10⁹`.** Write the recurrence as a matrix:

```
┌          ┐   ┌      ┐ ┌          ┐
│  f(m)    │ = │ 1  e │ │ f(m-1)   │
│  f(m-1)  │   │ 1  0 │ │ f(m-2)   │
└          ┘   └      ┘ └          ┘

so   (f(n), f(n-1))ᵀ  =  M^(n-1) · (e+1, 1)ᵀ
```

**Read it as:** one step of the recurrence is one matrix multiply, so
`n-1` steps is one matrix power — `O(log n)` `2×2` multiplies.

- `M` — the companion matrix of `f(m) = f(m-1) + e·f(m-2)`
- `ᵀ` — column vector

**The algorithm, in steps.**

1. Factor `k = p_1^{e_1} · … · p_r^{e_r}` by trial division over
   primes up to `√(10⁹) ≈ 31623`. `r ≤ 9`, because
   `2·3·5·7·11·13·17·19·23 = 223 092 870` and adding 29 overshoots
   `10⁹`.
2. For each `e_j`, compute `f(n, e_j)` by binary exponentiation of the
   `2×2` matrix.
3. Multiply the `r` results mod `10⁹ + 7`. If `k = 1` there are no
   primes, the empty product is 1 — and indeed the only array is all
   ones.

**Worked trace, `n = 3, k = 4 = 2²`** (`e = 2`, single prime):

| `m` | `f(m)` | from |
|---|---|---|
| 0 | 1 | base |
| 1 | 3 | `e + 1` |
| 2 | 5 | `3 + 2·1` |
| 3 | **11** | `5 + 2·3` |

11 — matching the enumerated list in section 1.

**Invariant.** After processing prime `p_j`, the running product equals
the number of ways to choose the exponent-of-`p_1 … p_j` coordinates of
the whole array consistently. Because the coordinates are independent,
the product over all primes counts each array exactly once.

---

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;

public class Main {

    static final int MOD = 1_000_000_007;
    static final int LIM = 31623;      // > sqrt(10^9)
    static int[] primes;
    static int pc = 0;

    public static void main(String[] args) throws IOException {
        sieve();
        FastIO io = new FastIO();
        int t = io.nextInt();
        while (t-- > 0) {
            int n = io.nextInt();
            int k = io.nextInt();
            long ans = 1;
            for (int i = 0; i < pc; i++) {
                int p = primes[i];
                if ((long) p * p > k) break;
                if (k % p != 0) continue;
                int e = 0;
                while (k % p == 0) { k /= p; e++; }
                ans = ans * f(n, e) % MOD;
            }
            if (k > 1) ans = ans * f(n, 1) % MOD;   // last big prime
            io.println(ans);
        }
        io.flush();
    }

    static void sieve() {
        boolean[] comp = new boolean[LIM + 1];
        primes = new int[3500];
        for (int i = 2; i <= LIM; i++) {
            if (comp[i]) continue;
            primes[pc++] = i;
            for (long j = (long) i * i; j <= LIM; j += i) {
                comp[(int) j] = true;
            }
        }
    }

    // f(m) = f(m-1) + e*f(m-2), f(0)=1, f(1)=e+1
    static long f(int n, int e) {
        long[] m = {1, e, 1, 0};        // companion matrix
        long[] r = {1, 0, 0, 1};        // identity
        int p = n - 1;                  // n >= 2, so p >= 1
        while (p > 0) {
            if ((p & 1) == 1) r = mul(r, m);
            m = mul(m, m);
            p >>= 1;
        }
        return (r[0] * (e + 1) + r[1]) % MOD;
    }

    // 2x2 row-major; each term < 2^60, sum fits in long
    static long[] mul(long[] a, long[] b) {
        long[] c = new long[4];
        c[0] = (a[0] * b[0] + a[1] * b[2]) % MOD;
        c[1] = (a[0] * b[1] + a[1] * b[3]) % MOD;
        c[2] = (a[2] * b[0] + a[3] * b[2]) % MOD;
        c[3] = (a[2] * b[1] + a[3] * b[3]) % MOD;
        return c;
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

Let `π = 3401` be the number of primes below `31623`, `r ≤ 9` the
number of distinct primes of `k`, and `D` the divisor count.

| Approach | Time per test | Space | Verdict |
|---|---|---|---|
| Divisor matrix `C^(n-1)` | `O(D³ log n)` | `O(D²)` | hopeless |
| Per-prime `2×2` power | `O(π + r log n)` | `O(π)` | ~0.05 s, AC |

Total work is `t · (π + 9·30·8)` ≈ `4·10⁶` operations. The sieve is
built once.

---

## 7. Gotchas

- **`k` is consumed by the factor loop.** After dividing out the small
  primes, the leftover `k > 1` is a single prime with exponent 1 —
  handle it, or `k = 999999937` silently returns 1.
- **The loop bound must test the *current* `k`.** `(long) p * p > k`
  after each division is what makes the scan stop early; cast to
  `long` out of habit (trap 3).
- **The primes multiply; positions inside a prime add.** One stray
  `+` between primes and the whole answer is nonsense.
- **Do not memoise on `k` alone.** The key is the pair `(n, k)`.
- **`e` reaches 29** (`2²⁹ < 10⁹`) and goes straight into the matrix.
  Keep the matrix entries `long` so `a[1] * b[2]` never touches `int`
  arithmetic.

---

## 8. Interview angle

- **The probe is "do independent coordinates factor?"** Any time a
  condition is stated with `gcd`, `lcm`, `AND`, `OR` or `XOR`, ask
  whether it decomposes per prime or per bit. If it does, an
  intractable product space becomes `r` tiny independent problems.
  Say that sentence before you write anything.
- **The follow-up is `gcd(a_i, a_{i+1}) = k`.** Same decomposition,
  but now every exponent is `≥ e_j` with at least one equal per pair —
  and the upper bound is unbounded unless the statement caps `a_i`,
  which is exactly the trap the interviewer is setting.
- **The second follow-up is the tree version**: `lcm` fixed on every
  edge of a tree, not a path. The per-prime chain DP becomes a
  two-state tree DP and the matrix power disappears, because `n` is a
  real size again.
- **Transfers to** LeetCode 1220 (Count Vowels Permutation — a
  transition matrix raised to a power), 790 (Domino and Tromino
  Tiling — the recurrence-then-matrix instinct), and every "count
  length-`n` strings avoiding a local pattern" problem.
