# 24. Tasks and Deadlines

> **CSES 1630** · [Task page](https://cses.fi/problemset/task/1630)
> **Difficulty** ★★☆☆☆ · **Pattern** Greedy, shortest job first
> **LeetCode cousin** Largest Number — LC 179 (same exchange argument)
> **Harness** FastIO required

## 1. The problem

You have `n` tasks and one machine. Task `i` takes `aᵢ` units of time
and has deadline `dᵢ`. You start at time `0`, run tasks one after
another with no gaps, and **every task must be done**. If a task
finishes at time `f`, its reward is `d − f` — which may be negative.
Choose the order that maximises the total reward.

**Input.** First line `n`. Then `n` lines, each with `aᵢ` and `dᵢ`.

**Output.** One integer: the maximum total reward.

| Quantity | Bound |
|---|---|
| `n` | `1 ≤ n ≤ 2·10⁵` |
| `aᵢ`, `dᵢ` | `1 ≤ aᵢ, dᵢ ≤ 10⁶` |
| Time limit | 1.00 s |
| Memory limit | 512 MB |

**Example.**

```
Input:
3
6 10
8 15
5 12

Output:
2
```

Run the tasks in duration order `5, 6, 8`. They finish at `5, 11, 19`,
so the rewards are `12−5`, `10−11`, `15−19` = `7 − 1 − 4 = 2`.

## 2. What is really being asked

**Split the objective and the deadlines evaporate.** The total reward
is `Σ(dᵢ − fᵢ) = Σdᵢ − Σfᵢ`. Every task runs no matter what, so `Σdᵢ`
is a constant you can compute before deciding anything. Maximising the
reward is therefore *exactly* minimising `Σfᵢ`, the sum of completion
times.

- `Σ` (sigma) — sum over all `n` tasks
- `fᵢ` — the clock reading when task `i` finishes

**So the deadlines are decoration.** They contribute one fixed number
and never influence the order. Half the difficulty of this problem is
believing that, because the word "deadline" screams *sort by deadline*.

**What is left is a classic.** "Minimise the sum of completion times on
one machine" is shortest-processing-time-first — the scheduler your OS
calls SJF. The interview content is not the answer but the **proof**,
and there are two clean ones.

## 3. Brute force

**The honest first idea.** Try every order, compute the reward, take
the best. It is the only approach that needs no insight at all, and
saying it out loud costs you nothing.

**Cost.** Time `O(n! · n)`, space `O(n)`.

```
n = 12  ⇒  12! · 12 ≈ 5.7·10⁹ ops  ⇒  ~60 s already
n = 2·10⁵ ⇒ 200000! — more orders than atoms in the universe
```

**The tempting wrong greedy.** "It says deadline, so sort by deadline
ascending" — earliest-deadline-first. It is `O(n log n)` and it is
simply incorrect here, because EDF minimises *lateness*, not the sum of
completion times. The sample kills it: by deadline the order is
`10, 12, 15` → durations `6, 5, 8` → finishes `6, 11, 19`, giving
`Σf = 36` and reward `37 − 36 = 1`, short of the true answer `2`.

That near-miss is the point of this problem. Two plausible `O(n log n)`
greedies exist and only one is right, so you must be able to prove it.

## 4. Optimal approach

Compare two orders on the sample. `Σd = 10 + 15 + 12 = 37` either way.

```
  by deadline: 6, 5, 8        by duration: 5, 6, 8
  ┌──────┬────────┐           ┌──────┬────────┐
  │ dur  │ finish │           │ dur  │ finish │
  ├──────┼────────┤           ├──────┼────────┤
  │  6   │    6   │           │  5   │    5   │
  │  5   │   11   │           │  6   │   11   │
  │  8   │   19   │           │  8   │   19   │
  └──────┴────────┘           └──────┴────────┘
          Σf = 36                     Σf = 35
    reward 37 − 36 = 1          reward 37 − 35 = 2  ◀
```

**Proof 1 — the weight form.** Write the order as `a₍₁₎, a₍₂₎, …` and
expand the completion times:

```
Σf  =  Σ over positions i of  (n − i + 1) · a₍ᵢ₎
```

**Read it as:** the task in position `i` is paid for once in its own
finishing time and once again inside the finishing time of each of the
`n − i` tasks behind it, so its duration is counted `n − i + 1` times.

- `a₍ᵢ₎` — the duration of whichever task you placed in position `i`
- `n − i + 1` — a weight that *decreases* as `i` grows

Check on the sample: `3·5 + 2·6 + 1·8 = 15 + 12 + 8 = 35` ✓. The
weights are fixed by position, so you are pairing a fixed decreasing
weight list with your durations. To minimise a sum of products, pair
the biggest weight with the smallest value — the rearrangement
inequality. That means **shortest duration first**.

**Proof 2 — the adjacent exchange argument.** This is the one to say
out loud. Take any order and any two neighbours, task `x` then task
`y`, starting at clock `S`.

```
x then y:  f(x) = S + aₓ ,  f(y) = S + aₓ + a_y
           contribution = 2S + 2aₓ + a_y
y then x:  contribution = 2S + 2a_y + aₓ
difference = (2aₓ + a_y) − (2a_y + aₓ) = aₓ − a_y
```

**Read it as:** swapping two neighbours changes the total by exactly
the difference of their durations, and nothing else in the schedule
moves — the pair occupies the same time window either way.

So if `aₓ > a_y`, swapping strictly improves the answer. An optimal
order therefore has no neighbouring pair out of duration order, which
means it is sorted ascending by duration. ∎

**The steps.**

1. Read every `(aᵢ, dᵢ)`; accumulate `Σd` as a `long`, keep only the
   durations in an array.
2. Sort the durations ascending.
3. Sweep once with a running clock; add the clock to `Σf` after each
   task.
4. Print `Σd − Σf`.

**Invariant.** After processing the first `i` sorted tasks, `clock` is
their total duration and `sumF` is the minimum achievable sum of
completion times for any `i` of the tasks.

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;
import java.util.Arrays;

public class Main {

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt();
        int[] dur = new int[n];
        long sumD = 0;
        for (int i = 0; i < n; i++) {
            dur[i] = io.nextInt();
            sumD += io.nextInt();   // deadlines only enter as a sum
        }
        Arrays.sort(dur);           // shortest job first

        long clock = 0, sumF = 0;
        for (int i = 0; i < n; i++) {
            clock += dur[i];        // this task's finishing time
            sumF += clock;
        }
        io.println(sumD - sumF);    // may legitimately be negative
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

## 6. Complexity

| Approach | Time | Space | Verdict at n = 2·10⁵ |
|---|---|---|---|
| All permutations | `O(n! · n)` | `O(n)` | dies past n ≈ 11 |
| Sort by deadline | `O(n log n)` | `O(n)` | fast, **wrong answer** |
| Sort by duration | `O(n log n)` | `O(n)` | ~0.1 s, clean AC |

## 7. Gotchas

- **`Σf` overflows `int` by four orders of magnitude.** Total run time
  reaches `2·10⁵ · 10⁶ = 2·10¹¹`, and `Σf` is a sum of `n` such clock
  readings: up to `4·10¹⁶`. Both `clock` and `sumF` are `long`
  (toolkit trap 3). `Σd` alone reaches `2·10¹¹` — also a `long`.
- **The answer is often negative, and that is correct.** Do not clamp
  it at zero and do not print `0` when everything misses its deadline.
  With one task `a = 10, d = 1` the answer is `−9`.
- **Sorting by deadline is the trap the problem is built around.** It
  is the natural reading of the statement and it fails the given
  sample — always run the sample before trusting a greedy.
- **Durations, not `(a, d)` pairs, are what you sort.** Keeping pairs
  forces objects or packed `long`s for no benefit; once `Σd` is banked,
  the deadlines are dead weight.
- **`Arrays.sort(int[])` is dual-pivot quicksort** with an adversarial
  worst case (toolkit §4.2). Since `aᵢ ≤ 10⁶`, the bulletproof
  alternative here is a counting sort into an `int[1_000_001]` bucket
  array — `O(n + 10⁶)` and immune by construction.

## 8. Interview angle

- **What is probed:** whether you can strip a constant out of an
  objective. `Σ(dᵢ − fᵢ) = Σdᵢ − Σfᵢ` is the entire problem; the
  scheduling is textbook once you see it. Interviewers love this
  because candidates who miss it chase a deadline-based greedy forever.
- **The follow-up they always ask:** "prove shortest-first is optimal."
  Give the adjacent exchange argument — two neighbours, swap, the delta
  is `aₓ − a_y`, nothing else moves. It is three lines and it
  generalises to every "sort by some key" greedy you will ever write.
- **The second follow-up:** "now tasks have weights `wᵢ` and the cost
  is `Σ wᵢ fᵢ`." Redo the same exchange: swapping neighbours is an
  improvement when `aₓ/wₓ > a_y/w_y`, so you sort by the ratio
  `aᵢ/wᵢ`. That is Smith's rule, and it is the standard hard follow-up.
- **Transfers to:** LC 179 Largest Number and LC 1665 Minimum Initial
  Energy — both are "sort by a comparator you must justify by an
  adjacent swap", which is the reusable skill here.
