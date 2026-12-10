# Performance report
No measured TTID/TTFD, frame jank, CPU, memory, battery, or storage under real usage for this change. No performance improvement or 120Hz/zero-power claim is verified. The baseline APK was about 3.5 MiB on disk; this is artifact size, not runtime memory.

Measure with a non-debuggable profileable build and Macrobenchmark StartupTimingMetric / FrameTimingMetric on representative low-end and POCO hardware; record device, OS, compilation mode, iteration counts, median and tails; battery/CPU separately under controlled screen/network/idle and active states. Profile before optimizing. [Android Macrobenchmark guidance](https://developer.android.com/topic/performance/baselineprofiles/measure-baselineprofile).
