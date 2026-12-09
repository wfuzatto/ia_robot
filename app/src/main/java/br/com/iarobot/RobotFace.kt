package br.com.iarobot

import android.content.Context
import android.graphics.*
import android.os.SystemClock
import android.view.View
import kotlin.math.*
import kotlin.random.Random

class RobotFace(context: Context): View(context) {
    var expression = Expression.NORMAL
    var gazeX = 0f
    var gazeY = 0f
    private var smoothX=0f
    private var smoothY=0f
    private var open=1f
    private var nextBlink=SystemClock.uptimeMillis()+3000
    private var blinkUntil=0L
    private val paint=Paint(Paint.ANTI_ALIAS_FLAG)
    override fun onDraw(c: Canvas) {
        super.onDraw(c)
        c.drawColor(Color.rgb(4,8,15))
        val now=SystemClock.uptimeMillis()
        if(now>nextBlink) { blinkUntil=now+150; nextBlink=now+Random.nextLong(2500,6000) }
        val goal=if(now<blinkUntil || expression==Expression.SLEEP) 0.08f else 1f
        open+=(goal-open)*0.35f
        smoothX+=(gazeX.coerceIn(-1f,1f)-smoothX)*0.12f
        smoothY+=(gazeY.coerceIn(-1f,1f)-smoothY)*0.12f
        val size=min(width*0.18f,height*0.45f)
        if(size<=0f) return
        val t=now/1000.0
        val breathe=(1.0+0.025*sin(t*2.0)).toFloat()
        val color=when(expression) {
            Expression.HAPPY -> Color.rgb(111,255,198)
            Expression.THINKING -> Color.rgb(160,155,255)
            Expression.SAD -> Color.rgb(120,155,220)
            else -> Color.rgb(104,230,255)
        }
        for(i in 0..1) {
            val x=width*(if(i==0) 0.34f else 0.66f)+smoothX*size*0.33f
            val y=height*0.48f+smoothY*size*0.25f
            val h=size*breathe*open*(when(expression){
                Expression.SURPRISED -> 1.25f
                Expression.THINKING -> if(i==0) 0.8f else 0.5f
                Expression.SAD -> 0.60f
                else -> 1f
            })
            c.save()
            c.translate(x,y)
            if(expression==Expression.SAD) c.rotate(if(i==0) -15f else 15f)
            paint.color=color; paint.style=Paint.Style.FILL
            paint.alpha=32
            c.drawRoundRect(-size*0.58f,-h*0.60f,size*0.58f,h*0.60f,size*0.42f,size*0.42f,paint)
            paint.alpha=255
            if(expression==Expression.HAPPY && open>0.5f) {
                paint.style=Paint.Style.STROKE; paint.strokeWidth=size*0.14f; paint.strokeCap=Paint.Cap.ROUND
                c.drawArc(-size*0.47f,-size*0.24f,size*0.47f,size*0.74f,195f,150f,false,paint)
                paint.style=Paint.Style.FILL
            } else c.drawRoundRect(-size*0.48f,-h*0.5f,size*0.48f,h*0.5f,size*0.35f,size*0.35f,paint)
            c.restore()
        }
        if(expression==Expression.SPEAKING || expression==Expression.LISTENING || expression==Expression.THINKING) {
            paint.color=color
            for(i in -2..2) {
                val h=(0.08+0.07*abs(sin(t*8+i))).toFloat()*size
                val x=width/2f+i*size*0.12f
                c.drawRoundRect(x-size*0.025f,height*0.83f-h,x+size*0.025f,height*0.83f+h,8f,8f,paint)
            }
        }
        postInvalidateOnAnimation()
    }
}
