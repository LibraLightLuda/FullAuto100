// The host polls this object. No Java interface is exposed to web content.
((enterStovePoints, identity, expected) => {
  if (location.origin !== 'https://reward.onstove.com' || !/^\/ko\/?$/.test(location.pathname)
      || !expected || identity() !== expected || document.hidden || window.stove100?.running || window.__stove100Background) return false;
  let request = 0, acknowledged = 0, finished = false;
  const close = async () => {
    const ticket = ++request;
    const end = Date.now() + 8000;
    while (acknowledged < ticket) {
      if (Date.now() > end || window.stove100?.stopped) throw Error('미션 창 정리를 확인하지 못했습니다.');
      await new Promise(resolve => setTimeout(resolve, 40));
    }
  };
  window.__stove100Background = {
    options: {enterStovePoints: enterStovePoints === true, actionJitter: true, mobileMissions: true},
    async click(element) {
      if (location.origin !== 'https://reward.onstove.com' || !/^\/ko(?:\/event|\/)?$/.test(location.pathname)
          || identity() !== expected || document.hidden || !element?.isConnected || element.disabled ||
          element.getAttribute('aria-disabled') === 'true' || window.stove100?.stopped)
        throw Error('화면 또는 버튼이 바뀌어 중지했습니다.');
      element.click();
    },
    begin: close, close, async finish() { finished = true; },
    snapshot(ack) {
      if (ack === request) acknowledged = ack;
      const s = window.stove100;
      if (!s || identity() !== expected || location.origin !== 'https://reward.onstove.com' || !/^\/ko(?:\/event|\/)?$/.test(location.pathname)) return null;
      const missions = (s.reportableMissions || s.missionResults).filter(m => m.status !== 'excluded');
      const received = missions.filter(m => m.received).length;
      const slots = s.slots, bonus = s.drawMilestones;
      const unit = (n,total) => n + (total == null ? '' : '/' + total);
      const summary = '보상 ' + unit(received,s.missionsReady ? missions.length : null)
        + '  ·  슬롯 ' + unit(slots?.completed || 0,slots?.target)
        + '  ·  뽑기 ' + unit(s.completed,s.target);
      const omissions = [];
      if (finished) {
        omissions.push(...(s.pending || []));
        if (slots?.status === 'unconfirmed' || (slots?.target > slots?.completed)) {
          const remaining = slots.target - slots.completed;
          omissions.push(remaining > 0 ? '오늘의 슬롯 · ' + remaining + '회 미확인' : '오늘의 슬롯 · 참여권 확인 필요');
        }
        if (s.target > s.completed) omissions.push('100 플레이크 뽑기 · ' + (s.target - s.completed) + '회 미확인');
        if (bonus?.total > bonus?.received) omissions.push('뽑기 누적 보상 · ' + (bonus.total - bonus.received) + '개 미확인');
      }
      const details = [
        s.error,
        bonus && '누적 보상  ' + unit(bonus.received,bonus.total),
        s.prizeEntry.confirmed && '경품 응모 완료',
        s.netChange != null && '플레이크 증감  ' + s.netChange.toLocaleString()
      ].filter(Boolean).join('\n').slice(0,1200);
      return {request,summary,details,omissions,balance: s.currentBalance, status: finished ? s.status : 'running',
        stage: missions.find(m=>m.status==='running')?.label?.slice(0,55) ||
          ({missions:'미션 확인',slots:'오늘의 슬롯',draws:'캡슐 뽑기'})[s.step] || '준비 중'};
    }
  };
  return true;
})
