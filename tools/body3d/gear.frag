#version 300 es
precision highp float;
in vec3 vNormal; uniform vec3 uColor; uniform float uShine; uniform vec4 uShadow; out vec4 color;
void main(){
  if (uShadow.a>0.) { color=uShadow; return; }
  vec3 n=normalize(vNormal); float d=.42+max(dot(n,normalize(vec3(-.45,.65,.65))),0.)*.6+max(dot(n,normalize(vec3(.8,.15,.45))),0.)*.18; d*=1.-pow(clamp(1.-n.z,0.,1.),3.)*.3;
  d=mix(d,1.,step(uShine,-.5)*.8);   // 墙的明暗压平，不然侧面看是一块黑板
  color=vec4(uColor*d+max(uShine,0.)*pow(max(dot(n,normalize(vec3(-.3,.5,.95))),0.),22.),1.);
}
