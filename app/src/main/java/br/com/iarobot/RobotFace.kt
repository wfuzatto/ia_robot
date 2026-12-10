package br.com.iarobot

import android.content.Context
import android.graphics.*
import android.os.SystemClock
import android.view.View
import kotlin.math.*
import kotlin.random.Random

class RobotFace(context: Context): View(context) {
    var expression = Expression.NORMAL
    var hasMess = false
    var hidden = false
        set(value) {
            if(field==value) return
            field=value
            postInvalidateOnAnimation()
        }
    var gazeX = 0f
    var gazeY = 0f
    private var smoothX=0f
    private var smoothY=0f
    private var open=1f
    private var nextBlink=SystemClock.uptimeMillis()+3000
    private var blinkUntil=0L
    private var pokedEye=-1
    private var pokeUntil=0L
    private var slipUntil=0L
    private var slipDirection=1f
    private val paint=Paint(Paint.ANTI_ALIAS_FLAG)
    override fun onDraw(c: Canvas) {
        super.onDraw(c)
        c.drawColor(Color.rgb(4,8,15))
        val now=SystemClock.uptimeMillis()
        if(hidden) return
        if(now>nextBlink) { blinkUntil=now+150; nextBlink=now+Random.nextLong(2500,6000) }
        val goal=if(now<blinkUntil || expression==Expression.SLEEP) 0.08f else 1f
        open+=(goal-open)*0.35f
        if(expression==Expression.SLEEP) { smoothX=0f; smoothY=0f; gazeX=0f; gazeY=0f }
        else {
            smoothX+=(gazeX.coerceIn(-1f,1f)-smoothX)*0.12f
            smoothY+=(gazeY.coerceIn(-1f,1f)-smoothY)*0.12f
        }
        val size=min(width*0.18f,height*0.45f)
        if(size<=0f) return
        val t=now/1000.0
        val breathe=if(expression==Expression.SLEEP) 1f else (1.0+0.025*sin(t*2.0)).toFloat()
        val color=when(expression) {
            Expression.HAPPY -> Color.rgb(111,255,198)
            Expression.THINKING -> Color.rgb(160,155,255)
            Expression.SAD -> Color.rgb(120,155,220)
            Expression.ANGRY -> Color.rgb(255,75,86)
            else -> Color.rgb(104,230,255)
        }
        c.save()
        if(now<slipUntil) {
            val progress=1f-(slipUntil-now)/900f
            val wobble=sin(progress*PI*3.0).toFloat()
            c.translate(slipDirection*width*0.18f*sin(progress*PI).toFloat(),height*0.025f*abs(wobble))
            c.rotate(slipDirection*12f*wobble,width/2f,height/2f)
        }
        for(i in 0..1) {
            val x=width*(if(i==0) 0.34f else 0.66f)+smoothX*size*0.33f
            val y=height*0.48f+smoothY*size*0.25f
            val eyeOpen=if(i==pokedEye && now<pokeUntil) 0.02f else open
            val h=size*breathe*eyeOpen*(when(expression){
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
            if(expression==Expression.ANGRY) {
                paint.style=Paint.Style.STROKE; paint.strokeWidth=size*0.12f; paint.strokeCap=Paint.Cap.ROUND
                c.drawLine(-size*0.43f,-h*0.65f,size*0.42f,-h*0.38f,paint)
                c.drawLine(-size*0.42f,-h*0.38f,size*0.43f,-h*0.65f,paint)
                paint.style=Paint.Style.FILL
                c.drawRoundRect(-size*0.48f,-h*0.28f,size*0.48f,h*0.50f,size*0.20f,size*0.20f,paint)
            } else if(expression==Expression.HAPPY && open>0.5f) {
                paint.style=Paint.Style.STROKE; paint.strokeWidth=size*0.14f; paint.strokeCap=Paint.Cap.ROUND
                c.drawArc(-size*0.47f,-size*0.24f,size*0.47f,size*0.74f,195f,150f,false,paint)
                paint.style=Paint.Style.FILL
            } else c.drawRoundRect(-size*0.48f,-h*0.5f,size*0.48f,h*0.5f,size*0.35f,size*0.35f,paint)
            c.restore()
        }
        if(expression==Expression.ANGRY) {
            paint.color=Color.rgb(255,75,86); paint.textSize=size*0.34f; paint.typeface=Typeface.create(Typeface.DEFAULT,Typeface.BOLD)
            c.drawText("#",width*0.78f,height*0.37f,paint)
        }
        if(hasMess) drawMess(c)
        if(expression==Expression.SPEAKING || expression==Expression.LISTENING || expression==Expression.THINKING) {
            paint.color=color
            for(i in -2..2) {
                val h=(0.08+0.07*abs(sin(t*8+i))).toFloat()*size
                val x=width/2f+i*size*0.12f
                c.drawRoundRect(x-size*0.025f,height*0.83f-h,x+size*0.025f,height*0.83f+h,8f,8f,paint)
            }
        }
        c.restore()
        postInvalidateOnAnimation()
    }

    fun eyeAt(x:Float,y:Float):Int? {
        val size=min(width*0.18f,height*0.45f)
        if(size<=0f || abs(y-height*0.48f)>size*0.62f) return null
        for(i in 0..1) if(abs(x-width*(if(i==0) 0.34f else 0.66f))<size*0.56f) return i
        return null
    }

    fun pokeEye(index:Int) { pokedEye=index; pokeUntil=SystemClock.uptimeMillis()+700 }

    fun slip(direction:Float) {
        slipDirection=if(direction<0f) -1f else 1f
        slipUntil=SystemClock.uptimeMillis()+900L
        invalidate()
    }

    fun hitMess(x:Float,y:Float)=hasMess && abs(x-width*0.50f)<width*0.09f && abs(y-height*0.75f)<height*0.09f

    private fun drawMess(c:Canvas) {
        val x=width*0.50f; val y=height*0.76f; val r=min(width,height)*0.018f
        paint.color=Color.rgb(143,83,40); paint.style=Paint.Style.FILL
        c.drawCircle(x,y,r,paint); c.drawCircle(x-r*0.7f,y+r*0.25f,r*0.65f,paint); c.drawCircle(x+r*0.7f,y+r*0.25f,r*0.65f,paint)
        paint.color=Color.rgb(255,235,180); paint.textSize=r*1.1f
        c.drawText("limpe",x-r*1.8f,y+r*2.2f,paint)
    }
}
