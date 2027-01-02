// The host polls this object. No Java interface is exposed to web content.
((enterStovePoints, identity, expected, batch) => {
  if (location.origin !== 'https://reward.onstove.com' || !/^\/ko\/?$/.test(location.pathname)
      || !expected || identity() !== expected || document.hidden || window.stove100?.running || window.__stove100Background) return false;
  let request = 0, acknowledged = 0, finished = false;
  let tapId = 0, pendingTap = null;
  const canTap = element => location.origin === 'https://reward.onstove.com'
    && /^\/ko(?:\/event|\/)?$/.test(location.pathname) && identity() === expected && !document.hidden
    && element?.isConnected && !element.disabled && element.getAttribute('aria-disabled') !== 'true'
    && !element.closest('[inert]') && !window.stove100?.stopped && (!batch || Date.now() < batch.deadline);
  const tapPoint = element => {
    if (!canTap(element)) return null;
    const rect = element.getBoundingClientRect();
    const viewport = window.visualViewport;
    const left = viewport?.offsetLeft || 0, top = viewport?.offsetTop || 0;
    const x0 = Math.max(rect.left, left), y0 = Math.max(rect.top, top);
    const x1 = Math.min(rect.right, left + (viewport?.width || innerWidth));
    const y1 = Math.min(rect.bottom, top + (viewport?.height || innerHeight));
    if (x0 >= x1 || y0 >= y1) return null;
    const x = (x0 + x1) / 2, y = (y0 + y1) / 2;
    if (!element.contains(document.elementFromPoint(x, y))) return null;
    const scale = devicePixelRatio * (viewport?.scale || 1);
    return {x: (x - left) * scale, y: (y - top) * scale};
  };
  const close = async () => {
    const ticket = ++request;
    const end = Date.now() + 8000;
    while (acknowledged < ticket) {
      if (Date.now() > end || window.stove100?.stopped) throw Error('미션 창 정리를 확인하지 못했습니다.');
      await new Promise(resolve => setTimeout(resolve, 40));
    }
  };
  window.__stove100Background = {
    options: {enterStovePoints: enterStovePoints === true, actionJitter: true, mobileMissions: true, batch},
    async click(element) {
      if (pendingTap || !canTap(element)) throw Error('화면 또는 버튼이 바뀌어 중지했습니다.');
      if (!tapPoint(element)) element.scrollIntoView({block:'center', inline:'nearest', behavior:'instant'});
      if (!tapPoint(element)) throw Error('터치할 버튼이 화면에 보이지 않습니다.');
      const tap = pendingTap = {id: ++tapId, element, expires: Date.now() + 3000};
      try {
        while (tap.accepted === undefined && Date.now() < tap.expires && !window.stove100?.stopped)
          await new Promise(resolve => setTimeout(resolve, 40));
        if (tap.accepted !== true) throw Error('Android 터치를 확인하지 못했습니다.');
      } finally {
        pendingTap = null;
      }
    },
    begin: close, close, async finish() { finished = true; },
    snapshot(ack, tapAck, accepted) {
      if (ack === request) acknowledged = ack;
      if (pendingTap && pendingTap.id === tapAck) pendingTap.accepted = accepted;
      const s = window.stove100;
      if (!s || identity() !== expected || location.origin !== 'https://reward.onstove.com' || !/^\/ko(?:\/event|\/)?$/.test(location.pathname)) return null;
      const missions = (s.reportableMissions || s.missionResults).filter(m => m.status !== 'excluded');
      const received = missions.filter(m => m.received).length;
      const slots = s.slots, bonus = s.drawMilestones;
      const pending = batch?.kind === 'missions' && batch.slices > 1 ? s.batchPending : s.pending;
      const unit = (n,total) => n + (total == null ? '' : '/' + total);
      let summary = '보상 ' + unit(received,s.missionsReady ? missions.length : null)
        + '  ·  슬롯 ' + unit(slots?.completed || 0,slots?.target)
        + '  ·  뽑기 ' + unit(s.completed,s.target);
      const current = missions.find(m=>m.status==='running');
      let stage = current?.label?.slice(0,55) ||
        ({missions:'미션 확인',slots:'오늘의 슬롯',draws:'캡슐 뽑기'})[s.step] || '준비 중';
      const numbers = (start, completed, target, total, item, allCompleted = start + completed) =>
        '전체 ' + unit(allCompleted,total) + item + ' · 이번 ' + unit(completed,target) + item
        + (target ? ' · 목표 ' + start + '→' + (start + target) + item : '');
      if (batch?.kind === 'missions') {
        const receivedHere = missions.filter(m=>m.inBatch && m.received).length;
        summary = s.missionStart == null ? '' :
          numbers(s.missionStart,receivedHere,s.missionTarget,s.missionStart + missions.length,'개',s.missionStart + received);
        if (s.step === 'slots') {
          stage = '오늘의 슬롯' + (slots?.target ? ' ' + unit(slots.completed,slots.target) + '회' : ' 준비');
        } else if (current) {
          const action = ({visit:'미션 참여',claim:'보상 받기',prize:'경품 응모'})[current.stage] || '미션 준비';
          stage = action + ' · ' + current.label.slice(0,55);
        } else {
          stage = s.missionsReady ? '미션 결과 확인' : '미션 목록 확인';
        }
      } else if (batch?.kind === 'draws') {
        summary = s.startCount == null ? '' : numbers(s.startCount,s.completed,s.target,30,'회');
        if (s.startCount == null) stage = '룰렛 횟수 확인';
        else if (bonus) stage = '룰렛 누적 보상 ' + unit(bonus.received,bonus.total);
        else if (s.clicks > s.completed) stage = '룰렛 결과 확인';
        else stage = s.completed < s.target ? '룰렛 돌리기 준비' : '룰렛 회차 정리';
      }
      const omissions = [];
      if (finished) {
        omissions.push(...(pending || []));
        if (slots?.status === 'unconfirmed' || (slots?.target > slots?.completed)) {
          const remaining = slots.target - slots.completed;
          omissions.push(remaining > 0 ? '오늘의 슬롯 · ' + remaining + '회 미확인' : '오늘의 슬롯 · 참여권 확인 필요');
        }
        if (s.target > s.completed) omissions.push('100 플레이크 뽑기 · ' + (s.target - s.completed) + '회 미확인');
        if (bonus?.total > bonus?.received) omissions.push('뽑기 누적 보상 · ' + (bonus.total - bonus.received) + '개 미확인');
      }
      const details = [
        s.error,
        s.deferredMissions && '다음 회차  ' + s.deferredMissions + '개',
        bonus && '누적 보상  ' + unit(bonus.received,bonus.total),
        s.prizeEntry.confirmed && '경품 응모 완료',
        s.netChange != null && '플레이크 증감  ' + s.netChange.toLocaleString()
      ].filter(Boolean).join('\n').slice(0,1200);
      const point = pendingTap && pendingTap.accepted === undefined && Date.now() < pendingTap.expires
        && tapPoint(pendingTap.element);
      const tap = point ? {...point, id: pendingTap.id, sampled: Date.now(), expires: pendingTap.expires} : null;
      return {request,tap,summary,details,omissions,balance: s.currentBalance, status: finished ? s.status : 'running',stage};
    }
  };
  return true;
})
