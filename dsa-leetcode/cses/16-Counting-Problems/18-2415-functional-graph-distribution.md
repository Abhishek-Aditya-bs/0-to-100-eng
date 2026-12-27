# 18. Functional Graph Distribution

> **CSES 2415** · [Task page](https://cses.fi/problemset/task/2415)
> **Difficulty** ★★★★★ · **Pattern** Cycle + forest split, Stirling I
> **LeetCode cousin** Array Nesting — LC 565 (same object, no counting)
> **Harness** BufferedReader in, StringBuilder out (`n` lines)

## 1. The problem

A **functional graph** on `n` labelled nodes gives every node exactly one
outgoing edge — so it is just a function `f : V → V`, and there are `nⁿ`
of them. For each `k = 1 … n`, count the functional graphs with exactly
`k` connected components, modulo `10⁹ + 7`.

**Input.** One integer `n`.

**Output.** `n` lines: line `k` is the count for `k` components.

| Quantity | Bound |
|---|---|
| `n` | `1 ≤ n ≤ 5000` |
| Functional graphs | `nⁿ`, up to `5000⁵⁰⁰⁰` |
| Modulus | `10⁹ + 7` (prime) |
| Time limit | 1.00 s |

**Example.**

```
Input:
3

Output:
17
9
1
```

There are `3³ = 27` functions on three nodes, and `17 + 9 + 1 = 27`.
The single `3`-component graph is `f(v) = v` for all `v` — three
self-loops.

## 2. What is really being asked

**Every component is a rho.** Follow the out-edges from any node: you
must eventually repeat, so each component is exactly one directed cycle
with rooted trees feeding into it. That shape is why Pollard's rho is
called what it is.

```
      4 ──▶ 5 ──┐            component on {1,2,3,4,5,6}
                ▼
      6 ──▶ 1 ──▶ 2          cycle = 1 → 2 → 3 → 1
            ▲     │          trees: 4→5→1 and 6→1
            └─ 3 ◀┘
```

**Split the nodes into cyclic and non-cyclic.** Let `S` be the set of
nodes that actually lie on a cycle, `|S| = j`. Restricted to `S`, the
function `f` is a **permutation** — and the components of the whole
graph correspond one-to-one with the **cycles of that permutation**. So
"count by components" is "count permutations by cycles", which is the
**unsigned Stirling number of the first kind** `c(j, k)`.

**Everything else is a rooted forest.** The other `n − j` nodes hang off
`S` in trees pointing toward it. The generalized Cayley formula counts
those: the number of forests on `n` labelled nodes with a *specified*
set of `j` roots is `j · n^(n−j−1)`.

**So the answer is a weighted sum of a Stirling row** — three standard
facts multiplied together. The only engineering problem left is that
`n = 5000` forbids ever materialising the Stirling table.

## 3. Brute force

Enumerate all `nⁿ` functions, union-find the edges, count components.

**Cost.** Time `O(nⁿ · n α)`, space `O(n)`.

```
n =  6 ⇒ 6⁶  = 46 656              instant
n = 10 ⇒ 10¹⁰                      ~3 h
n = 5000                            10¹⁸⁴⁹⁴
```

**The natural clever approach also dies — and this is the interesting
part.** Problem 16 in this folder counted tournaments by components with
a `k`-fold convolution of the connected-component EGF, in `O(n³)`. Do
the same here and you get:

```
n = 5000 ⇒ n³ = 1.25·10¹¹ ops ⇒ ~20 min   TLE
```

That problem allowed `n ≤ 500`; this one allows `n ≤ 5000`, and the
constraint is the message. The `O(n³)` route has to go, replaced by a
decomposition that reaches the answer in one `O(n²)` pass.

## 4. Optimal approach

### 4.1 The three-factor formula

Pick the cyclic set first:

```
            n
 T(n,k)  =  Σ   C(n,j) · c(j,k) · j · n^(n-j-1)
           j=k
```

**Read it as:** choose which `j` nodes sit on cycles, make them a
permutation with exactly `k` cycles, and hang the remaining nodes off
them as a rooted forest.

- `C(n,j)` — which labels are cyclic (**multiplication principle**)
- `c(j,k)` — unsigned Stirling number of the first kind: permutations of
  `j` items with exactly `k` cycles
- `j · n^(n−j−1)` — forests on `n` nodes with those `j` nodes as roots
  (**generalized Cayley**); at `j = n` the exponent is `−1` and the term
  is `n · n⁻¹ = 1`, the empty forest

**Worked trace, `n = 3`.** Weights `w[j] = C(3,j)·j·3^(2−j)`:

```
w[1] = 3·1·3¹ = 9     w[2] = 3·2·3⁰ = 6     w[3] = 1·3·3⁻¹ = 1

Stirling row j=1: c(1,1)=1
             j=2: c(2,1)=1  c(2,2)=1
             j=3: c(3,1)=2  c(3,2)=3  c(3,3)=1

k=1 : 9·1 + 6·1 + 1·2 = 17
k=2 :       6·1 + 1·3 =  9
k=3 :             1·1 =  1
                        ---
                   sum = 27 = 3³   ✓
```

### 4.2 Getting to `O(n²)` without the Stirling table

A `5000 × 5000` table of `long` is `200 MB` — over budget, and filling it
is `2.5·10⁷` cells you then only read once. Use the defining identity
instead:

```
 x(x+1)(x+2)...(x+j-1)  =  Σ  c(j,k) · x^k
                           k
```

**Read it as:** the rising factorial of degree `j` is the generating
polynomial of row `j` of the Stirling triangle — its `x^k` coefficient
*is* `c(j,k)`.

- `x^(j rising)` — the product of `j` consecutive shifts of `x`
- the identity is exactly how the Stirling recurrence
  `c(j,k) = c(j−1,k−1) + (j−1)·c(j−1,k)` arises

Therefore the whole answer is a single polynomial:

```
         n
 Q(x) =  Σ  w[j] · x(x+1)...(x+j-1)      and  T(n,k) = [x^k] Q(x)
        j=1
```

Build it incrementally. Keep one array `p` holding the current rising
factorial and one accumulator `q`:

```
 p  ←  1
 for j = 1 .. n:
     p  ←  p · (x + (j-1))        O(j) work, in place, descending
     q  ←  q + w[j] · p           O(j) work
 answer for k is q[k]
```

**Invariant.** Before step `j`, `p[i] = c(j−1, i)` for every `i`, and
`q[k]` already holds `Σ_{t<j} w[t] · c(t, k)`. Row `j` of the Stirling
triangle is created and consumed inside one iteration and never stored.

Both loops are `O(n)` per `j`, so the whole thing is `O(n²)` time in
`O(n)` memory — `2.5·10⁷` operations for `n = 5000`.

## 5. Java solution

```java
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;

public class Main {

    static final int MOD = 1_000_000_007;

    public static void main(String[] args) throws IOException {
        BufferedReader br = new BufferedReader(
                new InputStreamReader(System.in));
        int n = Integer.parseInt(br.readLine().trim());

        long[] fact = new long[n + 1], invf = new long[n + 1];
        fact[0] = 1;
        for (int i = 1; i <= n; i++) fact[i] = fact[i - 1] * i % MOD;
        invf[n] = power(fact[n], MOD - 2);
        for (int i = n; i > 0; i--) invf[i - 1] = invf[i] * i % MOD;

        long[] nPow = new long[n + 1];
        nPow[0] = 1;
        for (int e = 1; e <= n; e++) nPow[e] = nPow[e - 1] * n % MOD;
        long invN = power(n, MOD - 2);        // for the j = n term

        // w[j] = C(n,j) * j * n^(n-j-1)
        long[] w = new long[n + 1];
        for (int j = 1; j <= n; j++) {
            long t = fact[n] * invf[j] % MOD * invf[n - j] % MOD;
            t = t * j % MOD;
            t = t * (j == n ? invN : nPow[n - j - 1]) % MOD;
            w[j] = t;
        }

        long[] p = new long[n + 1];   // rising factorial coefficients
        long[] q = new long[n + 1];   // the accumulated answer
        p[0] = 1;
        for (int j = 1; j <= n; j++) {
            long m = j - 1;           // p <- p * (x + j - 1)
            for (int i = j; i >= 1; i--)
                p[i] = (p[i - 1] + m * p[i]) % MOD;
            p[0] = p[0] * m % MOD;    // kills p[0] at j = 1, forever

            long wj = w[j];
            for (int i = 1; i <= j; i++)
                q[i] = (q[i] + wj * p[i]) % MOD;
        }

        StringBuilder sb = new StringBuilder();
        for (int k = 1; k <= n; k++)
            sb.append(q[k]).append('\n');
        System.out.print(sb);
    }

    static long power(long base, long e) {
        long r = 1; base %= MOD;
        while (e > 0) {
            if ((e & 1) == 1) r = r * base % MOD;
            base = base * base % MOD;
            e >>= 1;
        }
        return r;
    }
}
```

**Verified.** `javac --release 11` clean; the official sample `3` prints
`17 / 9 / 1`. This exact program was diffed against exhaustive
enumeration of all `nⁿ` functions with union-find component counting for
`n = 1 … 6` — every line matched, and each row summed to `nⁿ`
(`[1]`, `[3,1]`, `[17,9,1]`, `[142,95,18,1]`, `[1569,1220,305,30,1]`).
At `n = 100`, `1000` and `5000` the printed rows still sum to
`nⁿ mod p`. Runtime at `n = 5000`: `0.09 s`.

## 6. Complexity

| Approach | Time | Space | Verdict at `n = 5000` |
|---|---|---|---|
| Enumerate functions | `O(nⁿ · n)` | `O(n)` | dead by `n = 9` |
| EGF convolution `cᵏ` | `O(n³)` | `O(n²)` | `1.25·10¹¹`, TLE |
| Stirling table + weights | `O(n²)` | `O(n²)` | `200 MB`, MLE |
| Rising factorial in place | `O(n²)` | `O(n)` | `2.5·10⁷`, ~0.2 s |

## 7. Gotchas

- **The exponent `n − j − 1` goes negative.** At `j = n` it is `−1` and
  `nPow[-1]` throws. The right value is `n⁻¹ mod p`, which makes that
  term `1` — the "all nodes on cycles, no forest" case, a plain
  permutation count.
- **Do not materialise the Stirling triangle.** `5000²` longs is
  `200 MB` against a `512 MB` limit, before JVM overhead. The rising
  factorial hands you one row at a time in `O(n)` memory.
- **The in-place multiply must descend.** `p[i] = p[i-1] + m·p[i]` reads
  the old `p[i-1]`; ascending `i` clobbers it and quietly builds a
  different triangle.
- **`m` must be a `long`.** `m * p[i]` with `m = 4999` and `p[i]` near
  `10⁹` is `5·10¹²` — fine in `long`, silently wrong in `int`.
- **Rows sum to `nⁿ`.** The best self-check available: at `n = 4` the
  output must be `142, 95, 18, 1`, summing to `256`.
- **Output through a `StringBuilder`.** `5000` calls to
  `System.out.println` is trap 2 in `00-Java-Toolkit.md` and costs more
  than the entire `O(n²)` computation.

## 8. Interview angle

- **The probe is "a function is a graph".** Saying "outdegree one means
  every component is a cycle with trees hanging off it" in the first
  thirty seconds is the whole conceptual step.
- **The follow-up is where the cycles come from** — "why are the
  components the cycles of a permutation?" Because `f` restricted to the
  cyclic nodes is a bijection, and each tree drains into one cycle.
- **The constraint is a hint, and interviewers use it that way.** The
  jump from `n ≤ 500` (problem 16) to `n ≤ 5000` here is the examiner
  telling you the `O(n³)` convolution is not the intended route. Read
  the bounds before you pick the algorithm.
- **Transfers to** LC 565 (Array Nesting) and LC 457 (Circular Array
  Loop), which walk exactly this structure, and to Pollard's rho, whose
  runtime analysis is the expected cycle length of a random functional
  graph.
