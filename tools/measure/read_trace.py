"""Reads a recording of record.sh: python read_trace.py stutter.gz [package of the keyboard]
Needs: pip install perfetto. Prints the numbers to compare between two recordings."""
import gzip, sys, tempfile
from perfetto.trace_processor import TraceProcessor

path = sys.argv[1]
if path.endswith('.gz'):
    with gzip.open(path) as f, tempfile.NamedTemporaryFile(delete=False, suffix='.pftrace') as out:
        out.write(f.read())
        path = out.name
tp = TraceProcessor(trace=path)
IME = sys.argv[2] if len(sys.argv) > 2 else 'com.touchtype.swiftkey'
ORBL = 'com.jvytrbl.launcher.release'
T = '(select start_ts from trace_bounds)'
KEYS = f"""(select s.ts, s.dur, t.utid from slice s join thread_track tt on s.track_id=tt.id join thread t using(utid)
 join process p using(upid) where p.name='{IME}' and t.is_main_thread=1 and s.depth=0 and s.name like 'dispatchInputEvent MotionEvent%UP%')"""


def show(title, sql, limit=20):
    print('\n## ' + title)
    try:
        for i, row in enumerate(tp.query(sql)):
            if i >= limit:
                break
            print('  ' + ' | '.join(str(round(v, 2) if isinstance(v, float) else v) for v in row.__dict__.values()))
    except Exception as e:
        print('  not available:', str(e)[-200:])


show('Lost data (must be empty)', "select name, value from stats where value>0 and severity in ('data_loss','error')")
show('Key presses: count | average ms | worst ms | longer than 11 ms | longer than 16 ms',
     f"select count(*), avg(dur)/1e6, max(dur)/1e6, sum(dur>11.1e6), sum(dur>16e6) from {KEYS}")
show('Key presses by second: second | count | average ms | worst ms',
     f"select cast((ts-{T})/1e9 as int), count(*), avg(dur)/1e6, max(dur)/1e6 from {KEYS} group by 1", 40)
show('What the keyboard does in them (Running = computing, S = waiting, R = waiting for a core, D = storage): state | ms',
     f"select x.state, sum(min(x.ts+x.dur,k.ts+k.dur)-max(x.ts,k.ts))/1e6 from {KEYS} k join thread_state x on x.utid=k.utid and x.ts<k.ts+k.dur and x.ts+x.dur>k.ts group by 1 order by 2 desc")
show('On which cores: core | ms',
     f"select s.cpu, sum(min(s.ts+s.dur,k.ts+k.dur)-max(s.ts,k.ts))/1e6 from {KEYS} k join sched s on s.utid=k.utid and s.ts<k.ts+k.dur and s.ts+s.dur>k.ts group by 1")
show('Average speed of each core: core | MHz | highest MHz',
     "select cpu, sum(v*d)/sum(d)/1000, max(v)/1000 from (select t.cpu cpu, c.value v, lead(c.ts) over(partition by c.track_id order by c.ts)-c.ts d from counter c join cpu_counter_track t on c.track_id=t.id where t.name='cpufreq') where d>0 group by 1")
show('Processor time: process | ms',
     "select coalesce(p.name,t.name), sum(s.dur)/1e6 from sched s join thread t using(utid) left join process p using(upid) where t.tid!=0 and s.dur>0 group by 1 order by 2 desc", 15)
show("The launcher by second: second | ms",
     f"select cast((s.ts-{T})/1e9 as int), sum(s.dur)/1e6 from sched s join thread t using(utid) join process p using(upid) where p.name='{ORBL}' group by 1", 40)
show('Late frames: process | why | count',
     "select p.name, a.jank_type, count(*) from actual_frame_timeline_slice a join process p using(upid) where a.jank_type!='None' group by 1,2 order by 3 desc", 12)
show('Activities: second | what',
     f"select (s.ts-{T})/1e9, substr(s.name,1,90) from slice s where s.name like 'launching: %' or s.name='activityStop' order by 1")
