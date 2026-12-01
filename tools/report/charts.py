import matplotlib; matplotlib.use('Agg')
import matplotlib.pyplot as plt, numpy as np
F='/tmp/claude-1002/report/fig/'
plt.rcParams.update({'font.family':'DejaVu Sans','font.size':11,'axes.spines.top':False,'axes.spines.right':False})
C=['#9aa5b1','#e9a23b','#3b82c4','#1f9d6b']
V=['Nearest free (baseline)','Priority greedy','Hungarian batch','Hungarian + pre-positioning']
metro={'Mean response (min)':[15.58,15.72,15.67,14.10],'p95 response (min)':[44.50,41.50,39.50,37.17],
       'Critical mean (min)':[11.48,11.88,11.72,9.43],'Critical p95 (min)':[33.33,28.17,27.17,22.0]}
fig,ax=plt.subplots(figsize=(10,4.6)); x=np.arange(4); w=.2
for i in range(4):
    vals=[metro[k][i] for k in metro]; b=ax.bar(x+(i-1.5)*w,vals,w,color=C[i],label=V[i])
    ax.bar_label(b,fmt='%.1f',fontsize=8,padding=2)
ax.set_xticks(x,list(metro)); ax.set_ylabel('minutes (lower is better)'); ax.legend(frameon=False,fontsize=9,ncol=2)
ax.set_title('Response times by strategy, metro fleet (39 units), 2,500 incidents')
fig.tight_layout(); fig.savefig(F+'c_metro.png',dpi=200)
fig,ax=plt.subplots(figsize=(10,4.2))
wt={'Within target (%)':[72.80,73.92,74.0,77.24],'Critical within target (%)':[38.57,38.57,37.14,51.43]}
x=np.arange(2)
for i in range(4):
    b=ax.bar(x+(i-1.5)*w,[wt[k][i] for k in wt],w,color=C[i],label=V[i]); ax.bar_label(b,fmt='%.1f',fontsize=8,padding=2)
ax.set_xticks(x,list(wt)); ax.set_ylabel('% of incidents (higher is better)'); ax.legend(frameon=False,fontsize=9,ncol=2,loc='upper right'); ax.set_ylim(0,95)
ax.set_title('Share of incidents reached within the target time')
fig.tight_layout(); fig.savefig(F+'c_target.png',dpi=200)
# fleets
fl=['Compact (12)','City (26)','Metro (39)']; base=[39.39,18.13,15.58]; best=[34.11,15.72,14.10]
fig,ax=plt.subplots(figsize=(8,4)); x=np.arange(3)
b1=ax.bar(x-.18,base,.36,color=C[0],label=V[0]); b2=ax.bar(x+.18,best,.36,color=C[3],label=V[3])
ax.bar_label(b1,fmt='%.1f',fontsize=9); ax.bar_label(b2,fmt='%.1f',fontsize=9)
ax.set_xticks(x,fl); ax.set_ylabel('mean response (min)'); ax.legend(frameon=False); ax.set_title('Effect of fleet size on mean response time')
fig.tight_layout(); fig.savefig(F+'c_fleet.png',dpi=200)
# models
m=['Rule-based','ML (no safety floor)','ML + safety floor (deployed)']
met={'Type accuracy':[85.0,91.4,91.4],'Severity accuracy':[21.8,81.6,61.4],'Severity ±1 level':[60.2,99.4,85.4],'Location top-1':[98.4,98.4,98.4]}
fig,ax=plt.subplots(figsize=(10,4.4)); x=np.arange(4); w=.26; mc=['#9aa5b1','#3b82c4','#1f9d6b']
for i in range(3):
    b=ax.bar(x+(i-1)*w,[met[k][i] for k in met],w,color=mc[i],label=m[i]); ax.bar_label(b,fmt='%.1f',fontsize=8,padding=2)
ax.set_xticks(x,list(met)); ax.set_ylabel('% on 500 held-out messages'); ax.set_ylim(0,112); ax.legend(frameon=False,fontsize=9,ncol=3,loc='upper center')
ax.set_title('Extractor comparison')
fig.tight_layout(); fig.savefig(F+'c_models.png',dpi=200)
# latency
st=['detect','extract','geocode','engine','total']
p50=[0.01,2.05,0.09,0.81,3.07]; p95=[0.03,2.83,0.58,4.27,6.92]; p99=[0.06,5.60,0.86,22.01,33.78]
fig,ax=plt.subplots(figsize=(9,4)); x=np.arange(5); w=.26
for i,(n,v,c) in enumerate([('p50',p50,'#1f9d6b'),('p95',p95,'#3b82c4'),('p99',p99,'#e9a23b')]):
    b=ax.bar(x+(i-1)*w,v,w,color=c,label=n); ax.bar_label(b,fmt='%.2f',fontsize=7,padding=2)
ax.set_xticks(x,st); ax.set_ylabel('milliseconds'); ax.legend(frameon=False); ax.set_title('Per-stage latency at 3,000 messages/min (1,500 messages, 0 failures)')
fig.tight_layout(); fig.savefig(F+'c_latency.png',dpi=200)
print('ok')
