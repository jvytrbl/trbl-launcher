#!/system/bin/sh
# On the phone: sh record.sh (D=seconds, W=seconds to get ready). Records what every app's threads are doing, to see why typing stutters.
# No typed text, no messages, no screen content.
OUT=/data/misc/perfetto-traces/stutter.pftrace; END=/data/local/tmp/stutter.gz; D=${D:-20}
rm -f $OUT $END
dev() { grep -E '^(pswpin|pswpout|pgmajfault) ' /proc/vmstat; }
echo "$(getprop ro.product.model), Android $(getprop ro.build.version.release), home: $(cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.HOME | tail -1), keyboard: $(settings get secure default_input_method | cut -d/ -f1), on for $(cut -d. -f1 /proc/uptime) s"
echo ">>> Go to the chat and start typing now. Do NOT send. (8 s)"; sleep ${W:-8}
echo ">>> Recording. Keep typing for $D seconds ..."
dev > /data/local/tmp/s0
cat <<CFG | perfetto --txt -c - -o $OUT >/dev/null 2>/data/local/tmp/serr
duration_ms: ${D}000
buffers { size_kb: 65536 fill_policy: RING_BUFFER }
buffers { size_kb: 8192 fill_policy: RING_BUFFER }
data_sources { config { name: "linux.ftrace" target_buffer: 0 ftrace_config {
 ftrace_events: "sched/sched_switch" ftrace_events: "sched/sched_waking" ftrace_events: "sched/sched_blocked_reason"
 ftrace_events: "power/cpu_frequency" ftrace_events: "vmscan/mm_vmscan_direct_reclaim_begin" ftrace_events: "vmscan/mm_vmscan_direct_reclaim_end"
 ftrace_events: "vmscan/mm_vmscan_kswapd_wake" ftrace_events: "vmscan/mm_vmscan_kswapd_sleep" ftrace_events: "lowmemorykiller/lowmemory_kill"
 atrace_categories: "gfx" atrace_categories: "view" atrace_categories: "input" atrace_categories: "am" atrace_categories: "wm" atrace_categories: "binder_driver" atrace_categories: "dalvik"
 atrace_apps: "com.touchtype.swiftkey" atrace_apps: "com.google.android.inputmethod.latin" atrace_apps: "com.whatsapp" atrace_apps: "com.jvytrbl.launcher.release"
 compact_sched { enabled: true } } } }
data_sources { config { name: "android.surfaceflinger.frametimeline" target_buffer: 0 } }
data_sources { config { name: "linux.process_stats" target_buffer: 1 process_stats_config { scan_all_processes_on_start: true proc_stats_poll_ms: 5000 } } }
data_sources { config { name: "linux.sys_stats" target_buffer: 1 sys_stats_config { meminfo_period_ms: 1000 vmstat_period_ms: 1000 } } }
CFG
dev > /data/local/tmp/s1
if [ -s $OUT ]; then gzip -c $OUT > $END; echo ">>> Done. Size: $(($(wc -c < $END)/1048576)) MB"; else echo "Nothing was recorded:"; head -5 /data/local/tmp/serr; fi
awk 'NR==FNR{a[$1]=$2;next}{print $1,$2-a[$1]}' /data/local/tmp/s0 /data/local/tmp/s1
rm -f /data/local/tmp/s0 /data/local/tmp/s1 $OUT
