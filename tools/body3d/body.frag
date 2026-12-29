#version 300 es
precision highp float;
in vec3 vNormal; in vec3 vRest; in vec3 vFiber; in float vCavity; in vec4 vFlags;   // vFlags：发力 短裤 有肌肉 主要还是辅助
uniform float uWork; uniform vec4 uShadow;   // uShadow.a 大于 0 时只画影子
out vec4 color;
float h(float x){ return fract(sin(x*91.345)*47453.5453); }
float noise(float x){ float i=floor(x), f=fract(x); f=f*f*(3.-2.*f); return mix(h(i),h(i+1.),f); }
void main(){
  if (uShadow.a>0.) { color=uShadow; return; }
  vec3 n=normalize(vNormal);
  // 肌纤维：沿纤维方向拉长的细条纹。条纹比像素还细的地方（远看、两块肌肉交界）淡掉，动起来才不会闪
  float u=dot(vRest,normalize(vFiber+vec3(1e-4))), w=fwidth(u);
  float s=mix(noise(u*15.+sin(vRest.y*1.9)*.35),.5,smoothstep(.2,.8,w*15.))*.6+mix(noise(u*33.),.5,smoothstep(.2,.8,w*33.))*.4, muscle=vFlags.z*(1.-vFlags.y);
  float d=.38+max(dot(n,normalize(vec3(-.45,.65,.65))),0.)*.54+max(dot(n,normalize(vec3(.8,.15,.45))),0.)*.17;
  d*=1.-pow(clamp(1.-n.z,0.,1.),2.6)*.5;   // 底数不能是负的，有的显卡会算出黑点
  d*=1.-clamp(vCavity,0.,1.)*.66;
  d*=1.-muscle*(1.-s)*.2-(1.-muscle)*(1.-vFlags.y)*.1;   // 没有肌肉的地方（脸、手、骨头）压暗一点，不然像反光
  vec3 c=mix(vec3(.985,.985,.99)*d, vec3(.27,.29,.33)*(.55+d*.75), vFlags.y);
  // 越用力颜色越深越亮
  vec3 hot=mix(vec3(.72,.12,.05),vec3(1.,.56,.32),clamp(d*1.15-.18,0.,1.))*(1.-(1.-s)*.18);
  hot=mix(mix(c,hot,.72)*vec3(1.02,1.,1.),hot*1.06,uWork);
  // 辅助的肌肉只染一层浅色
  float lead=smoothstep(.55,.95,vFlags.w); hot=mix(mix(c,vec3(1.,.74,.56)*(.42+d*.62),.78),hot,lead);
  color=vec4(mix(c,hot,smoothstep(.38,.62,vFlags.x)*.96),1.);
}
