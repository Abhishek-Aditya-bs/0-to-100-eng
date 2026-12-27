# 11. Collecting Numbers

> **CSES 2216** · [Task page](https://cses.fi/problemset/task/2216)
> **Difficulty** ★★☆☆☆ · **Pattern** Invert to a position array
> **LeetCode cousin** none — pure CP (nearest idea: index maps, LC 128)
> **Harness** FastIO required

## 1. The problem

You are given an array containing each of the numbers `1 … n` exactly
once — a permutation. You collect the numbers in increasing order.
Each **round** is one left-to-right sweep of the array during which
you pick up every number you can, in order. Print how many rounds you
need to collect all `n` numbers.

**Input.** Line 1: the integer `n`. Line 2: `n` integers
`x₁ x₂ … xₙ`, a permutation of `1 … n`.

**Output.** One integer: the number of rounds.

| Quantity | Bound |
|---|---|
| `n` | `1 ≤ n ≤ 2 · 10⁵` |
| `xᵢ` | a permutation of `1 … n` |
| Time limit | 1.00 s |
| Memory limit | 512 MB |

**Example.**

```
Input:
5
4 2 1 5 3

Output:
3
```

Round 1 collects `1` (at index 3) and then finds no `2` to its right.
Round 2 collects `2` (index 2) then `3` (index 5). Round 3 collects
`4` (index 1) then `5` (index 4). Three sweeps.

## 2. What is really being asked

**You never need to simulate the sweeps.** A round ends the moment the
next number you want lies *behind* where you are standing. So the only
question that matters, for each `k` from `2` to `n`, is: does `k` sit
to the right of `k-1`, or to the left?

**Invert the array and the question becomes trivial.** Build
`pos[v]` = the index where value `v` lives. Then `k` and `k-1` are
collectable in the same sweep exactly when `pos[k] > pos[k-1]`. Every
time that fails you are forced to start a new round.

**So the answer is `1 + (number of descents in the position array)`.**
The transferable trick is the inversion itself — when a problem talks
about values but the *order of positions* is what drives the process,
stop indexing by position and start indexing by value. The same move
turns "find duplicates in-place" and "next greater element by rank"
problems from messy into one-liners.

## 3. Brute force

**The honest first idea.** Simulate exactly what the statement says:
keep a pointer `want = 1`, sweep the array left to right, and whenever
`a[i] == want` increment `want`. When a sweep ends without finishing,
count a round and sweep again.

**Cost.** Time `O(n²)` worst case, space `O(n)`.

```
worst case: array n, n-1, …, 2, 1  ⇒  n rounds × n steps
n = 2·10⁵  ⇒  4·10¹⁰ array reads
Java does ~10⁸ simple ops/s  ⇒  ~400 s  ⇒  TLE (limit 1.00 s)
```

The descending permutation is the killer: every value needs its own
round, so the simulation degrades to full quadratic. It is worth
saying out loud in an interview — naming your own worst case is what
separates "I guessed" from "I analysed".

## 4. Optimal approach

**Build the inverse permutation.** For the sample `4 2 1 5 3`:

```
index i :   1   2   3   4   5
a[i]    :   4   2   1   5   3

value v :   1   2   3   4   5
pos[v]  :   3   2   5   1   4
             ╲ ╱     ╲ ╱
    pos[2] < pos[1]   pos[4] < pos[3]
       2  <  3           1  <  5
      ▼ break           ▼ break

rounds = breaks + 1 = 2 + 1 = 3
```

**Read it as:** walking the values `1, 2, … , n` in order, count how
many times the position jumps backwards; each backward jump forces one
extra sweep, and you always need at least one sweep.

- `pos[v]` — the index in the original array holding value `v`
- a *break* — a `v` with `pos[v] < pos[v-1]`

**Why a break costs exactly one round, no more.** Within a single
sweep you move only rightward, so a run of consecutive values whose
positions strictly increase is collected in one pass — no matter how
far apart they sit. The moment the positions step back you must
restart, but that restart collects the whole *next* increasing run.
So the rounds partition the values `1 … n` into maximal runs of
increasing position, and the number of runs is `breaks + 1`.

**The steps.**

1. Read the permutation; store `pos[a[i]] = i` instead of the array.
2. Set `rounds = 1`.
3. For `k = 2 … n`: if `pos[k] < pos[k-1]`, increment `rounds`.
4. Print `rounds`.

**Invariant.** After examining value `k`, `rounds` equals the number of
maximal increasing-position runs inside the value prefix `1 … k`.

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;

public class Main {

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt();
        int[] pos = new int[n + 1];   // pos[value] = index
        for (int i = 1; i <= n; i++) {
            int v = io.nextInt();
            pos[v] = i;               // invert as we read
        }
        int rounds = 1;
        for (int k = 2; k <= n; k++) {
            if (pos[k] < pos[k - 1]) rounds++;   // backward jump
        }
        io.println(rounds);
        io.flush();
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

No `long` anywhere: `rounds ≤ n ≤ 2·10⁵` and positions are `≤ 2·10⁵`,
both comfortably inside `int`. This is one of the few problems in this
section where that is true — do not let the habit slip elsewhere.

## 6. Complexity

| Approach | Time | Space | Verdict at n = 2·10⁵ |
|---|---|---|---|
| Simulate every sweep | `O(n²)` | `O(n)` | ~400 s — TLE |
| Position array + scan | `O(n)` | `O(n)` | Accepted, ~2·10⁵ ops |

## 7. Gotchas

- **Store positions, not values.** Writing `a[i] = v` and then hunting
  for each value is the quadratic trap. The single line
  `pos[v] = i` is the entire algorithm.
- **Seed `rounds = 1`, not `0`.** Even a perfectly sorted array needs
  one sweep. Seeding at `0` gives the right answer only for `n = 0`,
  which never occurs.
- **`n = 1` must print `1`.** The loop body never runs; the seed
  carries the answer. Check it — it is the cheapest test you have.
- **Size the array `n + 1`.** Values are `1`-based. Allocating `n` and
  writing `pos[n]` throws `ArrayIndexOutOfBoundsException` on the very
  first test, which on CSES reads as a runtime error, not a wrong
  answer.
- **Do not compare `a[i]` with `a[i-1]`.** The condition is about
  *consecutive values*, not consecutive positions. They are different
  arrays and the wrong one passes the sample by coincidence more often
  than you would like.

## 8. Interview angle

- **What is probed:** the change of index space. An interviewer wants
  to hear "let me index by value instead of by position" — that single
  sentence collapses a simulation into a scan, and it is the same idea
  behind rank arrays, inverse permutations, and cycle decomposition.
- **The follow-up is the next problem in this folder:** "now support
  `m` swaps, printing the answer after each." You cannot rescan; you
  recompute only the `O(1)` neighbourhood the swap disturbs. That is
  CSES 2217, file 12.
- **The second follow-up:** "what if the array is not a permutation —
  duplicates allowed?" The inverse map is no longer a function, and
  you need a list of positions per value plus a greedy pointer, which
  changes the complexity story completely. Worth saying you would ask
  about duplicates *before* writing code.
- **Transfers to:** any problem where the process is "sweep in value
  order but move in position order" — inverse-permutation warm-ups,
  cycle counting, and the rank arrays used in suffix-array
  construction.
