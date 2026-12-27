# 01. Josephus Queries

> **CSES 2164** · [Task page](https://cses.fi/problemset/task/2164)
> **Difficulty** ★★★☆☆ · **Pattern** Halving recursion on a circle
> **LeetCode cousin** Find the Winner of the Circular Game (LC 1823) —
> same circle, but it asks for the survivor, not the k-th death
> **Harness** FastIO required

---

## 1. The problem

`n` children numbered `1 … n` stand in a circle. Starting the count at
child `1`, every **second** child is removed: `2` goes first, then `4`,
and so on around and around until nobody is left. Given `n` and `k`,
report which child is the `k`-th one removed. Answer `q` such queries.

**Input.** First line `q`; then `q` lines, each with `n` and `k`.
**Output.** `q` lines, one answer per query.

**Constraints.**

| Quantity | Bound |
|---|---|
| `q` | `1 ≤ q ≤ 10⁵` |
| `k`, `n` | `1 ≤ k ≤ n ≤ 10⁹` |
| Time limit | 1.00 s |
| Memory limit | 512 MB |

**Example.**

```
Input
4
7 1
7 3
2 2
1337 1313

Output
2
6
1
1107
```

For `n = 7` the full removal order is `2 4 6 1 5 3 7`, so the 1st
removed is `2` and the 3rd is `6`. For `n = 2` it is `2 1`, so the 2nd
removed is `1`.

---

## 2. What is really being asked

**`n` is `10⁹` and `q` is `10⁵`, so the circle may never be built.**
Any answer that allocates an array of size `n`, or walks the circle
step by step, is dead before it starts. Only `O(log n)` per query
survives — and that bound is the hint: something must halve.

**One sweep round the circle kills exactly half of it.** Children
`2, 4, 6, …` die in order, which is `⌊n/2⌋` deaths with a closed form:
the `k`-th of them is child `2k`. So every query with `k ≤ ⌊n/2⌋` is
answered by one multiplication. Everything harder is a query that
survives the first sweep.

**What survives the sweep is the same problem, relabelled.** The odd
children stand in a circle again, the rule is unchanged, and the
pointer sits at a known place. So `josephus(n, k)` calls
`josephus(≈n/2, k − ⌊n/2⌋)` and maps the child it gets back into the
original numbering. Depth `log₂ 10⁹ ≈ 30`.

---

## 3. Brute force

**The honest first idea: keep the circle and delete from it.** A
Fenwick tree indexed by "how many are alive to my left" finds and
erases the next victim. Simulate `k` deletions, report the last.

**Cost.** Time `O(k log n)` per query, space `O(n)` per query.

```
n = 10⁹  ⇒  the array alone is 4 GB   (limit: 512 MB)
k = 10⁹, q = 10⁵  ⇒  10¹⁴ deletions
Java does ~10⁸ simple ops/s  ⇒  ~10⁶ s   ⇒  TLE (limit 1.00 s)
```

**Read it as:** the simulation fails twice over — it cannot even fit
the circle in memory, and if it could, one single query would already
exceed the time limit by six orders of magnitude.

---

## 4. Optimal approach

Take `n = 7`. Mark the first sweep: skip, kill, skip, kill, …

```
  index:   1   2   3   4   5   6   7
  pass 1:  .   ✗   .   ✗   .   ✗   .      ⌊7/2⌋ = 3 deaths
  order:       1st      2nd      3rd      child 2k dies k-th

  alive:   1       3       5       7   ← pointer stopped on 7

  new pos:   1   2   3   4       (⌈7/2⌉ = 4 children left)
  real   :   7   1   3   5
             ↑ skipped first, like position 1 of a new game
```

Position `1` maps to `n`, and position `j ≥ 2` maps to `2j − 3`. The
reduced game is a *fresh* game of size `4`, so recursion applies.

**When `n` is even it is simpler:** the sweep's last death is child `n`
itself, the pointer lands back on `1`, and the survivors
`1, 3, …, n−1` are already in counting order — position `j` is child
`2j − 1`.

**The steps.**

1. If `n = 1`, the only child is removed first: return `1`.
2. Let `half = ⌊n/2⌋`. If `k ≤ half`, the victim dies in sweep one:
   return `2k`.
3. Otherwise set `k' = k − half` and recurse on the survivors.
4. `n` even → `2 · josephus(half, k') − 1`.
5. `n` odd → let `p = josephus(half + 1, k')`; return `n` if `p = 1`,
   else `2p − 3`.

**Invariant.** At every level the sub-circle is an honest Josephus game
whose pointer sits immediately before position `1` — only the labels
differ.

**Worked trace, `n = 7, k = 6`.**

```
josephus(7, 6):  half = 3, k = 6 > 3, n odd, k' = 3
  josephus(4, 3): half = 2, k = 3 > 2, n even, k' = 1
    josephus(2, 1): half = 1, k = 1 ≤ 1 → 2
  back: 2·2 − 1 = 3
back: p = 3 ≠ 1 → 2·3 − 3 = 3
```

**Read it as:** the 6th child removed from a circle of 7 is child `3`,
which matches the hand-played order `2 4 6 1 5 3 7`.

- `half + 1` in the odd branch — `n` survives the sweep, so
  `⌈n/2⌉ = half + 1` children remain

---

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;

public class Main {

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int q = io.nextInt();
        while (q-- > 0) {
            int n = io.nextInt();
            int k = io.nextInt();
            io.println(josephus(n, k));
        }
        io.flush();
    }

    // label of the k-th child removed from the circle 1..n
    static int josephus(int n, int k) {
        if (n == 1) return 1;
        int half = n / 2;              // deaths in sweep one
        if (k <= half) return 2 * k;   // safe: 2k <= n <= 1e9
        if ((n & 1) == 0) {            // survivors relabel 1..half
            return 2 * josephus(half, k - half) - 1;
        }
        // n odd: survivor circle reads n, 1, 3, 5, ..., n-2
        int p = josephus(half + 1, k - half);
        return p == 1 ? n : 2 * p - 3;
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

| Approach | Time | Space | Verdict at max n |
|---|---|---|---|
| Simulate the circle | `O(q · k log n)` | `O(n)` | MLE, then TLE |
| Halving recursion | `O(q log n)` | `O(log n)` | ~3·10⁶ ops, AC |

`q log n = 10⁵ · 30 = 3·10⁶` calls, each a few integer ops.

---

## 7. Gotchas

- **Parity of `n` is the whole problem.** One branch for both parities
  passes `n = 2` and fails `n = 7` — the smallest case that exposes
  the `n`-goes-first shift. Hand-play it before submitting.
- **`int` is safe only because of the guard.** `2 * k` runs only when
  `k ≤ ⌊n/2⌋`, so it never passes `n ≤ 10⁹`. Hoist it above the `if`
  and it overflows.
- **The question is the `k`-th *removed*, not the survivor.** The
  classic formula `2·(n − 2^⌊log₂ n⌋) + 1` answers a different question
  and scores zero here.
- **Recursion depth is fine.** `n` at least halves per level, so ~30
  frames — toolkit trap 5 does not bite here.
- **`q = 10⁵` output lines means one `StringBuilder`** — a `println`
  per query (trap 2) is why a correct recursion still times out.

---

## 8. Interview angle

- **What is probed:** turning "simulate a process" into "find the
  self-similar structure". They wait for *one sweep halves the circle*.
- **The follow-up:** "now give me the survivor in `O(log n)`" (the
  classic formula) or "every `m`-th child instead of every second" —
  that one is `O(n)` recursion in general, and explaining *why* the
  halving trick stops working is the real answer.
- **Transfers to:** LC 1823, and every recursion that solves a
  shrunken instance and maps the answer back through a relabelling.
- **Say the invariant out loud.** "After each sweep the pointer sits
  immediately before the new position 1" is what turns a fiddly
  recursion into an obviously correct one.
