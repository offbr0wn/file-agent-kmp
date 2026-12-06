// The working phone in "Try it yourself". Plain DOM, no libraries.
(function(){
  var chat=document.getElementById('chat'),hint=document.getElementById('hint'),top=document.getElementById('dTop'),
      comp=document.getElementById('compText'),send=document.getElementById('send');
  var ASK='Sort my Downloads by type, please';
  var FILES=[['invoice-march.pdf','PDFs'],['boarding-pass.pdf','PDFs'],['IMG_2041.jpg','Images'],['WhatsApp-2.24.apk','Apps'],['screen-rec.mp4','Videos']];
  var state='home',picked=[];
  function el(tag,cls,html){var e=document.createElement(tag);if(cls)e.className=cls;if(html!=null)e.innerHTML=html;return e;}
  function add(e){chat.appendChild(e);chat.scrollTop=chat.scrollHeight;return e;}
  function who(){return el('div','who','<svg width="18" height="18" viewBox="0 0 24 24" aria-hidden="true"><rect width="24" height="24" rx="6" fill="#FF8A4C"/><path d="M12 6l1.6 4.4L18 12l-4.4 1.6L12 18l-1.6-4.4L6 12l4.4-1.6z" fill="#161616"/></svg>File Agent');}
  function setHint(t){hint.textContent=t;}
  function home(){
    state='home';chat.innerHTML='';top.textContent='File Agent';comp.textContent=ASK;picked=FILES.map(function(){return true;});
    add(el('div','home','<b>Hi there,</b><b>let’s tidy.</b>'));
    var q=add(el('button','quick','<small>Free, no AI needed</small><b>Sort Downloads<br>in one tap.</b><span>Quick sort</span>'));q.type='button';q.onclick=ask;
    add(el('div','lbl','IN DOWNLOADS'));
    add(el('div','qrow','<i></i><span>Old installers<small>3 files, 412 MB</small></span>'));
    add(el('div','qrow','<i></i><span>Screenshots<small>214 files</small></span>'));
    setHint('Try: tap the orange arrow to send the message.');
  }
  function ask(){
    if(state!=='home')return;state='thinking';chat.innerHTML='';top.textContent='Sort my Downloads';comp.textContent='Ask about this plan';
    add(el('div','me',ASK));add(who());var d=add(el('div','dots','<i></i><i></i><i></i>'));
    setHint('File Agent is reading the folder…');
    setTimeout(function(){d.remove();plan();},900);
  }
  function count(){return picked.filter(Boolean).length;}
  function plan(){
    state='plan';
    var c=el('div','card','Here’s the plan. Nothing moves until you say yes.<div class="big" id="pBig"></div>');
    FILES.forEach(function(f,i){
      var r=el('button','frow','<i></i><span><b>'+f[0]+'</b><small>To '+f[1]+'</small></span><em></em>');r.type='button';
      r.setAttribute('aria-pressed',picked[i]);
      r.onclick=function(){picked[i]=!picked[i];r.setAttribute('aria-pressed',picked[i]);upd();};
      c.appendChild(r);
    });
    var a=el('div','acts'),go=el('button','p'),no=el('button','s','Not now');go.type=no.type='button';a.appendChild(go);a.appendChild(no);c.appendChild(a);
    add(c);
    function upd(){var n=count();c.querySelector('#pBig').textContent=n+(n===1?' file':' files')+' to move';go.textContent='Move '+n+(n===1?' file':' files');go.disabled=!n;
      setHint(n===FILES.length?'Try: untick a file you want left alone.':'Now tap “Move '+n+(n===1?' file':' files')+'”.');}
    upd();go.onclick=moved;no.onclick=function(){add(who());add(el('div','card','No problem. Nothing was moved.'));restart();};
  }
  function folders(){var m={};FILES.forEach(function(f,i){if(picked[i])m[f[1]]=(m[f[1]]||0)+1;});return m;}
  function moved(){
    if(state!=='plan')return;state='moved';chat.innerHTML='';add(el('div','me',ASK));add(who());
    var m=folders(),n=count(),k=Object.keys(m);
    var c=el('div','card','<div class="big">Done.</div>'+n+(n===1?' file':' files')+' moved into '+k.length+(k.length===1?' folder':' folders')+'.');
    k.forEach(function(name){c.appendChild(el('div','frow','<i style="background:#3A2416"></i><span><b>'+name+'</b><small>'+m[name]+(m[name]===1?' file':' files')+'</small></span>'));});
    var a=el('div','acts'),u=el('button','s','Undo');u.type='button';a.appendChild(u);c.appendChild(a);add(c);
    u.onclick=function(){add(el('div','me','undo'));add(who());add(el('div','card','All '+n+(n===1?' file is':' files are')+' back in Downloads, exactly where '+(n===1?'it was':'they were')+'.'));u.disabled=true;restart();};
    setHint('Changed your mind? Tap Undo.');
  }
  function restart(){state='end';var b=add(el('button','sugg','Start again'));b.type='button';b.onclick=home;setHint('That’s it. Tap “Start again” to replay.');}
  send.onclick=function(){if(state==='home')ask();};
  home();
})();
