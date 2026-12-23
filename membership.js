(() => {
  const el=document.getElementById('members');
  if(!el) return;
  const fan=el.querySelector('.pass-fan'), stage=el.querySelector('.pass-stage');
  const cards=[...el.querySelectorAll('.member-card')], reduced=matchMedia('(prefers-reduced-motion: reduce)');
  let observer=null,raf=0,active=false;
  const allowed=()=>!reduced.matches && document.getElementById('motion-toggle')?.getAttribute('aria-pressed')!=='true';
  function draw(){
    raf=0;
    if(!active || !allowed()){fan.style.removeProperty('transform');return;}
    const box=stage.getBoundingClientRect(),p=Math.max(-1,Math.min(1,(innerHeight/2-(box.top+box.height/2))/(innerHeight*.75)));
    fan.style.transform='rotateX('+ (10+p*12).toFixed(2)+'deg) rotateY('+(-12+p*16).toFixed(2)+'deg) rotateZ('+(-7+p*3).toFixed(2)+'deg) translateY('+(p*14).toFixed(1)+'px)';
  }
  function request(){if(active && !raf)raf=requestAnimationFrame(draw);}
  function setup(){
    if(observer){observer.disconnect();observer=null;}
    if(!allowed()){el.classList.remove('members-motion');cards.forEach(c=>c.removeAttribute('data-pending'));fan.style.removeProperty('transform');return;}
    el.classList.add('members-motion');
    if('IntersectionObserver' in window){
      observer=new IntersectionObserver(entries=>entries.forEach(entry=>{
        if(entry.target===stage){active=entry.isIntersecting;request();}
        else if(entry.isIntersecting){entry.target.removeAttribute('data-pending');observer.unobserve(entry.target);}
      }),{threshold:.12});
      cards.forEach((c,i)=>{if(c.getBoundingClientRect().top>innerHeight){c.style.transitionDelay=(i%3*65)+'ms';c.setAttribute('data-pending','');observer.observe(c);}});
      observer.observe(stage);
    }else{active=true;request();}
  }
  addEventListener('scroll',request,{passive:true});addEventListener('resize',request,{passive:true});reduced.addEventListener('change',setup);
  for(const id of ['motion-toggle','motion-top'])document.getElementById(id)?.addEventListener('click',()=>setTimeout(setup,0));
  setup();
})();
