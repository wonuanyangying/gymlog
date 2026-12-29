#version 300 es
precision highp float;
// 所有零件都由“角点 + 圆角方向”拼出来：角点按半边长缩放，再沿圆角方向推出圆角半径，所以任何尺寸的边都是圆的
layout(location=0) in vec3 aCorner; layout(location=1) in vec3 aNormal;
uniform mat4 uViewProj; uniform mat3 uView; uniform mat4 uModel; uniform vec4 uSize;   // 半边长 xyz，圆角半径 w
out vec3 vNormal;
void main(){ mat3 t=mat3(uModel); vNormal=uView*(t*aNormal); gl_Position=uViewProj*(uModel*vec4(aCorner*(uSize.xyz-uSize.w)+aNormal*uSize.w,1.)); }
