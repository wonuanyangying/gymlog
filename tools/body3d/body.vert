#version 300 es
precision highp float;
layout(location=0) in vec3 aPos; layout(location=1) in vec4 aNormal; layout(location=2) in vec4 aBones; layout(location=3) in vec4 aWeights; layout(location=4) in vec4 aFiber; layout(location=5) in vec4 aGroups; layout(location=6) in vec2 aExtra;   // 肌肉隆起、皮肤拉直的程度
uniform mat4 uViewProj; uniform mat3 uView; uniform vec4 uQuat[60]; uniform vec4 uDual[60]; uniform float uActive[40]; uniform float uWork; uniform float uWaist;
out vec3 vNormal; out vec3 vRest; out vec3 vFiber; out float vCavity; out vec4 vFlags;
vec3 turn(vec4 q, vec3 v){ return v + 2.*cross(q.xyz, cross(q.xyz, v) + q.w*v); }
vec3 move(vec4 q, vec4 d, vec3 v){ return turn(q,v)+2.*(q.w*d.xyz-d.w*q.xyz+cross(q.xyz,d.xyz)); }
void main(){
  int g1=int(aGroups.x+.5), g2=int(aGroups.z+.5);
  // uActive：1 主要发力，.5 辅助，0 不发力；前 20 个是左半身，后 20 个是右半身
  int side=aPos.x<0. ? 20 : 0; float a1=uActive[g1+side], a2=uActive[g2+side], w1=aGroups.y/255., w2=aGroups.w/255., bare=1.-uWaist*step(.9,aFiber.w);
  // uWaist 为 1：腹肌（12、13）的颜色到裤腰为止。“练了哪里”是正对着看的，一直染到裆部不好看
  if (g1==12||g1==13) w1*=bare; if (g2==12||g2==13) w2*=bare;
  float on=min(step(.1,a1)*w1+step(.1,a2)*w2,1.), strong=(a1*w1+a2*w2)/max(on,.001);
  // 发力时肌肉鼓起来一点
  vec3 rest=aPos*(32767./1800.), p=rest+aNormal.xyz*aExtra.x*on*strong*uWork*.13;
  // 对偶四元数混合：关节转大了也不塌、不会拧细；腋下这种被拉开的地方再混进按位置的平均
  vec4 r=vec4(0.), d=vec4(0.), first=uQuat[int(aBones.x+.5)];
  for (int k=0;k<4;k++){ int b=int(aBones[k]+.5); float w=dot(uQuat[b],first)<0. ? -aWeights[k] : aWeights[k]; r+=w*uQuat[b]; d+=w*uDual[b]; }
  float l=length(r); r/=l; d/=l;
  vec3 line=vec3(0.);
  if (aExtra.y>.01) for (int k=0;k<4;k++){ int b=int(aBones[k]+.5); line+=aWeights[k]*move(uQuat[b],uDual[b],p); }
  p=mix(move(r,d,p),line,aExtra.y);
  vNormal=uView*turn(r,aNormal.xyz); vRest=rest; vFiber=aFiber.xyz; vCavity=max(aNormal.w,0.);
  vFlags=vec4(on, step(.9,aFiber.w), step(.3,aFiber.w)*(1.-step(.9,aFiber.w)), strong);
  gl_Position=uViewProj*vec4(p,1.);
}
